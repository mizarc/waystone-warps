package dev.mizarc.waystonewarps.infrastructure.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateLogicTest {
    @Test
    fun versionsAreReadWithOrWithoutAPrefixAndSuffix() {
        assertEquals(listOf(1, 8, 0), ReleaseVersion.parse("1.8.0"))
        assertEquals(listOf(1, 8, 0), ReleaseVersion.parse("v1.8.0"))
        assertEquals(listOf(1, 8), ReleaseVersion.parse("1.8"))
        assertEquals(listOf(1, 8, 0), ReleaseVersion.parse("1.8.0-beta.1"))
        assertNull(ReleaseVersion.parse("latest"))
        assertNull(ReleaseVersion.parse(""))
        assertNull(ReleaseVersion.parse("1..2"))
    }

    @Test
    fun aHigherVersionIsNewerAndNothingElseIs() {
        assertTrue(ReleaseVersion.isNewer("1.8.1", "1.8.0"))
        assertTrue(ReleaseVersion.isNewer("1.10.0", "1.9.9"))
        assertTrue(ReleaseVersion.isNewer("v2.0", "1.99.99"))
        assertFalse(ReleaseVersion.isNewer("1.8.0", "1.8.0"))
        assertFalse(ReleaseVersion.isNewer("v1.8.0", "1.8.0"))
        assertFalse(ReleaseVersion.isNewer("1.7.9", "1.8.0"))
        assertFalse(ReleaseVersion.isNewer("garbage", "1.8.0"))
        assertFalse(ReleaseVersion.isNewer("1.9.0", "garbage"))
    }

    @Test
    fun aFinalReleaseBeatsItsOwnPreRelease() {
        assertTrue(ReleaseVersion.isNewer("1.8.0", "1.8.0-beta"))
        assertFalse(ReleaseVersion.isNewer("1.8.0-beta", "1.8.0"))
        assertFalse(ReleaseVersion.isNewer("1.8.0-beta", "1.8.0-beta"))
    }

    @Test
    fun theDefaultLinkGivesTheLatestReleaseApi() {
        assertEquals("https://api.github.com/repos/storgephobia/waystones/releases/latest", GitHubLink.latestReleaseApi(GitHubLink.DEFAULT))
    }

    @Test
    fun commonFormsOfARepositoryLinkAreAccepted() {
        val api = "https://api.github.com/repos/o/r/releases/latest"
        for (link in listOf(
            "https://github.com/o/r", "https://github.com/o/r/", "https://github.com/o/r.git", "https://github.com/o/r/releases/latest",
            "https://github.com/o/r/releases/tag/v1.0", "https://www.github.com/o/r/releases", "  https://github.com/o/r/releases  "
        )) assertEquals(api, GitHubLink.latestReleaseApi(link), link)
    }

    @Test
    fun linksThatAreNotAGithubRepositoryAreRefused() {
        for (link in listOf(
            "http://github.com/o/r/releases", "https://github.com.evil.com/o/r", "https://evil.com/github.com/o/r", "https://github.com/o",
            "https://github.com/", "https://github.com/../r", "https://github.com/o/r r", "ftp://github.com/o/r", "not a url", ""
        )) assertNull(GitHubLink.latestReleaseApi(link), link)
    }

    @Test
    fun downloadsAreOnlyTrustedFromGithubOverHttps() {
        assertTrue(GitHubLink.isTrustedDownload("https://github.com/o/r/releases/download/v1/a.jar"))
        assertTrue(GitHubLink.isTrustedDownload("https://objects.githubusercontent.com/x/a.jar"))
        assertFalse(GitHubLink.isTrustedDownload("http://github.com/o/r/a.jar"))
        assertFalse(GitHubLink.isTrustedDownload("https://github.com.evil.com/a.jar"))
        assertFalse(GitHubLink.isTrustedDownload("https://evilgithubusercontent.com/a.jar"))
        assertFalse(GitHubLink.isTrustedDownload("not a url"))
    }

    private val sha = "a".repeat(64)
    private fun json(extra: String = "") = """
        {"tag_name":"v1.8.1","name":"Big update","html_url":"https://github.com/o/r/releases/tag/v1.8.1"$extra,
         "assets":[
           {"name":"Waystones-1.8.1-sources.jar","browser_download_url":"https://github.com/o/r/releases/download/v1.8.1/Waystones-1.8.1-sources.jar","size":10},
           {"name":"Waystones-1.8.1.jar","browser_download_url":"https://github.com/o/r/releases/download/v1.8.1/Waystones-1.8.1.jar","size":1234,"digest":"sha256:${sha.uppercase()}"},
           {"name":"notes.txt","browser_download_url":"https://github.com/o/r/releases/download/v1.8.1/notes.txt"}
         ]}
    """.trimIndent()

    @Test
    fun aReleaseIsReadWithItsAssetsAndChecksum() {
        val release = assertNotNull(ReleaseParser.parse(json()))
        assertEquals("v1.8.1", release.tag)
        assertEquals("1.8.1", release.version)
        assertEquals("Big update", release.title)
        assertEquals("https://github.com/o/r/releases/tag/v1.8.1", release.pageUrl)
        assertEquals(3, release.assets.size)
        val jar = release.assets.first { it.name == "Waystones-1.8.1.jar" }
        assertEquals(1234L, jar.size)
        assertEquals(sha, jar.sha256)
        assertNull(release.assets.first { it.name == "notes.txt" }.sha256)
    }

    @Test
    fun draftsPreReleasesAndBrokenAnswersAreIgnored() {
        assertNull(ReleaseParser.parse(json(""","draft":true""")))
        assertNull(ReleaseParser.parse(json(""","prerelease":true""")))
        assertNull(ReleaseParser.parse("""{"message":"Not Found"}"""))
        assertNull(ReleaseParser.parse("not json"))
        assertNull(ReleaseParser.parse(""))
    }

    @Test
    fun theRightJarIsPicked() {
        val release = assertNotNull(ReleaseParser.parse(json()))
        assertEquals("Waystones-1.8.1.jar", ReleaseParser.pickJar(release.assets, "Waystones-1.7.0.jar")?.name)
        val two = listOf(
            ReleaseAsset("Other-1.0.jar", "https://github.com/a", 1, null),
            ReleaseAsset("Waystones-1.8.1.jar", "https://github.com/b", 1, null)
        )
        assertEquals("Waystones-1.8.1.jar", ReleaseParser.pickJar(two, "Unrelated.jar")?.name)
        assertEquals("Other-1.0.jar", ReleaseParser.pickJar(two, "other-1.0.JAR")?.name)
        assertNull(ReleaseParser.pickJar(listOf(ReleaseAsset("notes.txt", "https://github.com/c", 1, null)), "Waystones.jar"))
    }

    @Test
    fun theJarNameKeepsTheOwnersNamingAndOnlySwapsTheVersion() {
        fun rename(file: String, version: String = "1.9.1") = JarName.renamed(file, "Waystones", version)
        assertEquals("Waystones-1.9.1.jar", rename("Waystones-1.9.0.jar"))
        assertEquals("Extras-Waystones-1.9.1-coolplugin.jar", rename("Extras-Waystones-1.9.0-coolplugin.jar"))
        assertEquals("waystones-v1.9.1.jar", rename("waystones-v1.8.0.jar"))
        assertEquals("Waystones_1.9.1_x.jar", rename("Waystones_1.9.0_x.jar"))
        assertEquals("Waystones-1.9.1.jar", rename("Waystones-1.9.0-pre1.jar"))
        assertEquals("Waystones-1.9.1-prefix.jar", rename("Waystones-1.9.0-prefix.jar"))
        assertEquals("Waystones-1.10.0-beta.2.jar", rename("Waystones-1.9.0.jar", "1.10.0-beta.2"))
    }

    @Test
    fun theJarNameIsLeftAloneWhenThereIsNothingToSwap() {
        assertNull(JarName.renamed("Waystones-1.9.1.jar", "Waystones", "1.9.1"))
        assertNull(JarName.renamed("Waystones.jar", "Waystones", "1.9.1"))
        assertNull(JarName.renamed("Other-1.0.jar", "Waystones", "1.9.1"))
        assertNull(JarName.renamed("Waystones-1.9.0.txt", "Waystones", "1.9.1"))
        assertNull(JarName.renamed("Waystones-1.9.0abc.jar", "Waystones", "1.9.1"))
        assertNull(JarName.renamed("Waystones-1.9.0.jar", "Waystones", "0.0.0"))
        assertNull(JarName.renamed("Waystones-1.9.0.jar", "Waystones", "latest"))
        assertNull(JarName.renamed("Waystones-1.9.0.jar", "Waystones", "1.9.1/../x"))
    }
}
