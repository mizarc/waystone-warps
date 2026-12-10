package dev.mizarc.waystonewarps.infrastructure.update

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The downloads that must work, and what is left in the update folder afterwards. */
class UpdateStagerAcceptTest {
    private val open = mutableListOf<StagerFixture>()
    private fun fx(trust: Trust = Trust.ALL) = StagerFixture(trust).also { open += it }

    @AfterTest
    fun closeAll() { open.forEach { it.close() } }

    @Test
    fun aGoodJarWithAMatchingChecksumIsStagedUnderTheRunningJarsName() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong(), sha = sha256Hex(bytes))))
        assertEquals(listOf(f.currentJar), f.files())
        assertContentEquals(bytes, File(f.folder, f.currentJar).readBytes())
    }

    @Test
    fun theChecksumIsComparedIgnoringCase() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong(), sha = sha256Hex(bytes).uppercase())))
    }

    @Test
    fun aGoodJarWithoutAChecksumIsStagedToo() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong(), sha = null)))
        assertEquals(listOf(f.currentJar), f.files())
    }

    @Test
    fun aQuotedPluginNameIsAccepted() {
        val f = fx()
        val bytes = jarBytes("name: 'WaystoneWarps'\nmain: x.Y\n")
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong())))
    }

    @Test
    fun theUpdateFolderIsCreatedWhenMissing() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertTrue(!f.folder.exists())
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong())))
        assertTrue(f.folder.isDirectory)
    }

    @Test
    fun anAlreadyStagedFileIsReplacedByTheNewDownload() {
        val f = fx()
        f.folder.mkdirs()
        File(f.folder, f.currentJar).writeText("old")
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong())))
        assertContentEquals(bytes, File(f.folder, f.currentJar).readBytes())
    }

    @Test
    fun aStagedFileWithTheSameChecksumIsNotDownloadedAgain() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        val release = f.release(size = bytes.size.toLong(), sha = sha256Hex(bytes))
        assertNull(f.stager.stage(release))
        assertEquals(1, f.server.requests.get())
        assertNull(f.stager.stage(release))
        assertEquals(1, f.server.requests.get())
        assertContentEquals(bytes, File(f.folder, f.currentJar).readBytes())
    }

    @Test
    fun aStagedFileWithoutAKnownChecksumIsDownloadedAgain() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        val release = f.release(size = bytes.size.toLong())
        assertNull(f.stager.stage(release))
        assertNull(f.stager.stage(release))
        assertEquals(2, f.server.requests.get())
    }

    @Test
    fun aLeftoverPartFileFromAnEarlierRunIsClearedBeforeDownloading() {
        val f = fx()
        f.folder.mkdirs()
        File(f.folder, "${f.currentJar}.part").writeText("junk from a crash")
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong())))
        assertEquals(listOf(f.currentJar), f.files())
    }

    @Test
    fun aRedirectBetweenTrustedAddressesIsFollowed() {
        val f = fx()
        val bytes = jarBytes()
        f.other.serve("/real.jar", body = bytes)
        f.server.redirect("/a.jar", f.other.base + "/real.jar")
        assertNull(f.stager.stage(f.release(size = bytes.size.toLong())))
        assertEquals(listOf(f.currentJar), f.files())
    }
}
