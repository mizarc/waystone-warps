package dev.mizarc.waystonewarps.infrastructure.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URI

/**
 * The parts of the updater that need no server: reading version numbers, turning a releases link into the GitHub API
 * address, reading the API's answer and picking the jar. Pure Kotlin so it is unit tested.
 */
object ReleaseVersion {
    private val VERSION = Regex("^[vV]?(\\d+(?:\\.\\d+)*)(?:[-+].*)?$")
    private val PRE_RELEASE = Regex("^[vV]?\\d+(?:\\.\\d+)*-")

    /** `v1.8.0`, `1.8` and `1.8.0-beta.1` give their numbers (1,8,0 / 1,8 / 1,8,0). Anything else gives null. */
    fun parse(text: String): List<Int>? {
        val match = VERSION.matchEntire(text.trim()) ?: return null
        return match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
    }

    fun isPreRelease(text: String): Boolean = PRE_RELEASE.containsMatchIn(text.trim())

    /** True when [candidate] is a higher version than [current]. Either one unreadable counts as not newer. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        // Same numbers: 1.8.0 is newer than 1.8.0-beta, but not the other way round
        return !isPreRelease(candidate) && isPreRelease(current)
    }
}

object GitHubLink {
    const val DEFAULT = "https://github.com/storgephobia/waystones/releases"

    private val NAME = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}")

    private fun httpsHost(url: String): Pair<URI, String>? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        return uri to host
    }

    /**
     * The API address of the latest release for a link like `https://github.com/owner/repo/releases` (a trailing
     * `/latest`, `/tag/v1.0` or `.git` is fine). Null for anything that is not an https github.com repository link.
     */
    fun latestReleaseApi(link: String): String? {
        val (uri, host) = httpsHost(link) ?: return null
        if (host != "github.com" && host != "www.github.com") return null
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        if (!NAME.matches(owner) || !NAME.matches(repo)) return null
        return "https://api.github.com/repos/$owner/$repo/releases/latest"
    }

    /** Release files are only downloaded over https from GitHub itself. */
    fun isTrustedDownload(url: String): Boolean {
        val host = httpsHost(url)?.second ?: return false
        return host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com")
    }
}

data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?)

data class ReleaseInfo(val tag: String, val title: String, val pageUrl: String, val assets: List<ReleaseAsset>) {
    /** The tag without a leading `v`, for showing to people. */
    val version: String get() = tag.removePrefix("v").removePrefix("V")
}

object ReleaseParser {
    /** Reads GitHub's "latest release" answer. Null when it is not valid, or is a draft or pre-release. */
    fun parse(json: String): ReleaseInfo? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val assets = root["assets"]?.jsonArray.orEmpty().mapNotNull { element ->
            val asset = element.jsonObject
            val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
            val sha = if (digest != null && digest.startsWith("sha256:")) digest.removePrefix("sha256:").lowercase() else null
            ReleaseAsset(name, url, asset["size"]?.jsonPrimitive?.longOrNull ?: -1L, sha)
        }
        ReleaseInfo(
            tag,
            root["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tag,
            root["html_url"]?.jsonPrimitive?.contentOrNull ?: "",
            assets
        )
    }.getOrNull()

    /** The plugin jar among a release's files: the one named like the current jar, else the only jar, else one named waystone. */
    fun pickJar(assets: List<ReleaseAsset>, currentJarName: String): ReleaseAsset? {
        val jars = assets.filter { asset ->
            asset.name.endsWith(".jar", ignoreCase = true) &&
                listOf("sources", "javadoc", "original").none { asset.name.contains(it, ignoreCase = true) }
        }
        return jars.firstOrNull { it.name.equals(currentJarName, ignoreCase = true) }
            ?: jars.singleOrNull()
            ?: jars.firstOrNull { it.name.contains("waystone", ignoreCase = true) }
    }
}

/**
 * Keeps the jar's file name in step with the plugin's version after an update. The update folder has to use the OLD
 * file name (the server only replaces a jar of the same name), so after the first start of a new version the file still
 * says the old version. Only the version number that follows the plugin name is swapped; everything else in the name
 * (a prefix, a suffix, the separator, a `v`) stays as the owner wrote it.
 */
object JarName {
    private val SAFE = Regex("[A-Za-z0-9._+-]+")

    /** The new file name, or null when there is nothing to change (no version in the name, already current, odd input). */
    fun renamed(fileName: String, pluginName: String, version: String): String? {
        if (!fileName.endsWith(".jar", ignoreCase = true) || pluginName.isBlank()) return null
        val numbers = ReleaseVersion.parse(version) ?: return null
        if (numbers.all { it == 0 } || !SAFE.matches(version)) return null
        val pattern = Regex(
            "(${Regex.escape(pluginName)}[-_ ]?[vV]?)" +
                "(\\d+(?:\\.\\d+)+(?:-(?:pre|rc|beta|alpha|snapshot)\\.?\\d+)?)" +
                "(?![A-Za-z0-9]|\\.\\d)",
            RegexOption.IGNORE_CASE
        )
        val found = pattern.find(fileName)?.groups?.get(2) ?: return null
        if (found.value == version) return null
        return fileName.replaceRange(found.range, version)
    }
}
