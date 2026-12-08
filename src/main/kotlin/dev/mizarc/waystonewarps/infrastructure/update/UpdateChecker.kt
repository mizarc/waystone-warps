package dev.mizarc.waystonewarps.infrastructure.update

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.application.services.UpdateStatus
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import java.util.zip.ZipFile

/**
 * Looks for a newer release on GitHub and, when `update.download` is on, puts the new jar in the server's update
 * folder (`plugins/update`), which the server installs on its next restart. The running plugin is never replaced.
 *
 * Safety: only https github.com links are accepted, files are only fetched from GitHub, the download must be a jar
 * of this plugin (its plugin.yml names it), and GitHub's SHA-256 for the file is checked when it gives one. All
 * network work runs on the async scheduler. Only an admin-chosen repository is ever trusted: point `update.url` at a
 * repository you trust.
 */
class UpdateChecker(
    private val plugin: WaystoneWarps,
    private val localization: LocalizationProvider
) : Listener {

    sealed interface Result {
        data class UpToDate(val current: String) : Result
        /** [staged] is true when the new jar is in the update folder; [problem] says why a wanted download failed. */
        data class Available(val release: ReleaseInfo, val current: String, val staged: Boolean, val problem: String?) : Result
        data class Failed(val reason: String) : Result
    }

    private companion object {
        const val PERMISSION = "waystonewarps.admin.update"
        const val MAX_BYTES = 100L * 1024 * 1024
        const val FIRST_CHECK_SECONDS = 30L
        const val USER_AGENT = "WaystoneWarps-Updater"
    }

    private val enabled = plugin.config.getBoolean("update.enabled", true)
    private val link = plugin.config.getString("update.url")?.trim()?.takeIf { it.isNotEmpty() } ?: GitHubLink.DEFAULT
    private val download = plugin.config.getBoolean("update.download", true)
    private val everyHours = plugin.config.getInt("update.check_hours", 12).coerceIn(1, 168)
    private val notifyAdmins = plugin.config.getBoolean("update.notify_admins", true)
    private val renameJar = plugin.config.getBoolean("update.rename_jar", true)

    /** The plugin's jar as it is named NOW (it changes when [renameJarToVersion] renames it). */
    @Volatile private var jarFile: File = plugin.jarFile

    private val http: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    @Volatile private var pending: Result.Available? = null
    @Volatile private var stagedTag: String? = null
    private var announcedTag: String? = null
    @Volatile private var lastFailure: String? = null
    private var task: ScheduledTask? = null

    /**
     * After an update the jar keeps its old file name (the update folder needs it). On the first start of the new
     * version this renames it to carry the new version number, keeping the rest of the owner's file name (see
     * [JarName]). Skipped when `update.rename_jar` is false, when a file of that name exists, or when an update is
     * waiting in the update folder under the old name. Servers that lock a running jar (Windows) just keep the old
     * name. Never throws.
     */
    fun renameJarToVersion() {
        if (!renameJar) return
        try {
            val current = jarFile
            val newName = JarName.renamed(current.name, plugin.name, plugin.pluginMeta.version) ?: return
            val target = File(current.absoluteFile.parentFile ?: return, newName)
            if (target.exists() || File(Bukkit.getUpdateFolderFile(), current.name).exists()) return
            Files.move(current.toPath(), target.toPath())
            jarFile = target
            plugin.logger.info("Renamed the plugin file ${current.name} to $newName to match the version " +
                "(update.rename_jar: false turns this off).")
        } catch (e: Throwable) {
            plugin.logger.fine("The plugin file could not be renamed: ${e.message}")
        }
    }

    /** Starts the periodic check and the join notice. Does nothing when `update.enabled` is false. */
    fun enable() {
        if (!enabled) return
        Bukkit.getPluginManager().registerEvents(this, plugin)
        task = Bukkit.getAsyncScheduler().runAtFixedRate(
            plugin, Consumer { automaticCheck() }, FIRST_CHECK_SECONDS, everyHours * 3600L, TimeUnit.SECONDS
        )
    }

    fun disable() {
        task?.cancel()
        task = null
        HandlerList.unregisterAll(this)
    }

    /** What the admin status view shows: is checking on, the newer release if one is known, the last failed check. */
    fun status(): UpdateStatus {
        val available = pending
        return UpdateStatus(enabled, available?.release?.version, available?.staged == true, lastFailure)
    }

    /** `/ww update`: checks now (whatever `update.enabled` says) and tells [sender] what it found. */
    fun checkNow(sender: CommandSender) {
        send(sender, text(sender, LocalizationKeys.UPDATE_CHECKING), NamedTextColor.GRAY)
        Bukkit.getAsyncScheduler().runNow(plugin, Consumer { report(sender, check()) })
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        val available = pending ?: return
        val player = event.player
        if (!notifyAdmins || !player.hasPermission(PERMISSION)) return
        player.scheduler.runDelayed(plugin, Consumer { report(player, available) }, null, 100L)
    }

    // ---------------------------------------------------------------------------------------------
    // Checking and downloading
    // ---------------------------------------------------------------------------------------------

    private fun automaticCheck() {
        when (val result = check()) {
            is Result.Available -> if (announcedTag != result.release.tag) {
                announcedTag = result.release.tag
                report(Bukkit.getConsoleSender(), result)
                if (notifyAdmins) Bukkit.getOnlinePlayers().filter { it.hasPermission(PERMISSION) }.forEach { report(it, result) }
            }
            is Result.Failed -> if (lastFailure != result.reason) {
                lastFailure = result.reason
                plugin.logger.warning("Update check failed: ${result.reason}")
            }
            is Result.UpToDate -> lastFailure = null
        }
    }

    @Synchronized
    private fun check(): Result {
        val current = plugin.pluginMeta.version
        val numbers = ReleaseVersion.parse(current)
        if (numbers == null || numbers.all { it == 0 }) return Result.Failed("this is a development build")
        val api = GitHubLink.latestReleaseApi(link)
            ?: return Result.Failed("update.url must be a https://github.com/<owner>/<repo>/releases link")
        val parsed = try {
            ReleaseParser.parse(fetch(api))
        } catch (e: Exception) {
            return Result.Failed(e.message ?: e.javaClass.simpleName)
        }
        val release = parsed ?: return Result.Failed("no published release found")

        if (!ReleaseVersion.isNewer(release.tag, current)) {
            pending = null
            return Result.UpToDate(current)
        }
        val problem = if (download && stagedTag != release.tag) stage(release) else null
        if (download && problem == null) stagedTag = release.tag
        val result = Result.Available(release, current, download && problem == null, problem)
        pending = result
        return result
    }

    private fun fetch(api: String): String {
        val request = HttpRequest.newBuilder(URI(api))
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .GET().build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        return when (response.statusCode()) {
            200 -> response.body()
            404 -> throw IOException("no release found at $link")
            else -> throw IOException("GitHub answered ${response.statusCode()}")
        }
    }

    /** Downloads the release jar into the update folder. Returns null on success, or what went wrong. */
    private fun stage(release: ReleaseInfo): String? {
        val jarName = jarFile.name
        val asset = ReleaseParser.pickJar(release.assets, jarName) ?: return "the release has no .jar file"
        if (!GitHubLink.isTrustedDownload(asset.url)) return "the download address is not on GitHub"
        if (asset.size > MAX_BYTES) return "the file is too large"
        val folder = Bukkit.getUpdateFolderFile()
        folder.mkdirs()
        val part = File(folder, "$jarName.part")
        val target = File(folder, jarName)
        return try {
            part.delete()
            val request = HttpRequest.newBuilder(URI(asset.url))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", USER_AGENT)
                .GET().build()
            val response = http.send(
                request,
                HttpResponse.BodyHandlers.ofFile(
                    part.toPath(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
                )
            )
            val problem = when {
                response.statusCode() != 200 -> "the download answered ${response.statusCode()}"
                part.length() == 0L || part.length() > MAX_BYTES -> "the downloaded file has a wrong size"
                asset.sha256 != null && !sha256(part).equals(asset.sha256, ignoreCase = true) -> "the checksum does not match"
                !isThisPlugin(part) -> "the downloaded file is not a ${plugin.name} jar"
                else -> null
            }
            if (problem != null) {
                part.delete()
                problem
            } else {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                null
            }
        } catch (e: Exception) {
            part.delete()
            e.message ?: e.javaClass.simpleName
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** True when the zip has a plugin.yml whose name is this plugin's. */
    private fun isThisPlugin(file: File): Boolean = try {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("plugin.yml")
            entry != null && Regex("(?m)^name:\\s*['\"]?${Regex.escape(plugin.name)}['\"]?\\s*$")
                .containsMatchIn(zip.getInputStream(entry).bufferedReader().readText())
        }
    } catch (e: Exception) {
        false
    }

    // ---------------------------------------------------------------------------------------------
    // Messages
    // ---------------------------------------------------------------------------------------------

    private fun report(target: CommandSender, result: Result) {
        when (result) {
            is Result.UpToDate -> send(target, text(target, LocalizationKeys.UPDATE_UP_TO_DATE, result.current), NamedTextColor.GREEN)
            is Result.Failed -> send(target, text(target, LocalizationKeys.UPDATE_FAILED, result.reason), NamedTextColor.RED)
            is Result.Available -> {
                val release = result.release
                send(target, text(target, LocalizationKeys.UPDATE_AVAILABLE, release.version, result.current, release.pageUrl), NamedTextColor.YELLOW)
                when {
                    result.staged -> send(target, text(target, LocalizationKeys.UPDATE_DOWNLOADED, release.version), NamedTextColor.GREEN)
                    result.problem != null -> send(target, text(target, LocalizationKeys.UPDATE_FAILED, result.problem), NamedTextColor.RED)
                    else -> send(target, text(target, LocalizationKeys.UPDATE_DOWNLOAD_OFF, release.pageUrl), NamedTextColor.GRAY)
                }
            }
        }
    }

    private fun text(target: CommandSender, key: String, vararg args: Any?): String =
        if (target is Player) localization.get(target.uniqueId, key, *args) else localization.getConsole(key, *args)

    /** Sends on the thread that owns the player (Folia needs this); the console can be written to from anywhere. */
    private fun send(target: CommandSender, message: String, color: NamedTextColor) {
        val component = Component.text(message, color)
        if (target is Player) {
            target.scheduler.run(plugin, Consumer { target.sendMessage(component) }, null)
        } else {
            target.sendMessage(component)
        }
    }
}
