package dev.mizarc.waystonewarps.infrastructure.update

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Duration
import java.util.zip.ZipFile

/**
 * Downloads a release jar into the update folder and checks it on the way: a trusted address (also after redirects),
 * a sane size, GitHub's SHA-256 when there is one, and a `plugin.yml` that names this plugin. Nothing reaches the
 * update folder unless every check passes. Split out of [UpdateChecker] so it can be tested without a server.
 */
class UpdateStager(
    private val http: HttpClient,
    private val updateFolder: () -> File,
    private val jarName: () -> String,
    private val pluginName: String,
    private val trusted: (String) -> Boolean = GitHubLink::isTrustedDownload,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val userAgent: String = DEFAULT_USER_AGENT,
    private val requestTimeout: Duration = Duration.ofMinutes(5)
) {
    companion object {
        const val DEFAULT_MAX_BYTES = 100L * 1024 * 1024
        const val DEFAULT_USER_AGENT = "WaystoneWarps-Updater"
    }

    /** Downloads the release jar into the update folder. Returns null on success, or what went wrong. */
    fun stage(release: ReleaseInfo): String? {
        val name = jarName()
        val asset = ReleaseParser.pickJar(release.assets, name) ?: return "the release has no .jar file"
        if (!trusted(asset.url)) return "the download address is not on GitHub"
        if (asset.size > maxBytes) return "the file is too large"
        val folder = updateFolder()
        folder.mkdirs()
        val part = File(folder, "$name.part")
        val target = File(folder, name)
        // Already staged (an update that was not applied before a restart): no second download, but only when
        // GitHub's checksum proves the file is the same one.
        if (asset.sha256 != null && target.isFile && sha256(target).equals(asset.sha256, ignoreCase = true) && isThisPlugin(target)) {
            return null
        }
        return try {
            part.delete()
            val request = HttpRequest.newBuilder(URI(asset.url))
                .timeout(requestTimeout)
                .header("User-Agent", userAgent)
                .GET().build()
            val response = http.send(
                request,
                HttpResponse.BodyHandlers.ofFile(
                    part.toPath(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
                )
            )
            val problem = when {
                response.statusCode() != 200 -> "the download answered ${response.statusCode()}"
                !trusted(response.uri().toString()) -> "the download was redirected away from GitHub"
                part.length() == 0L || part.length() > maxBytes -> "the downloaded file has a wrong size"
                asset.sha256 != null && !sha256(part).equals(asset.sha256, ignoreCase = true) -> "the checksum does not match"
                !isThisPlugin(part) -> "the downloaded file is not a $pluginName jar"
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
            entry != null && Regex("(?m)^name:\\s*['\"]?${Regex.escape(pluginName)}['\"]?\\s*$")
                .containsMatchIn(zip.getInputStream(entry).bufferedReader().readText())
        }
    } catch (e: Exception) {
        false
    }
}
