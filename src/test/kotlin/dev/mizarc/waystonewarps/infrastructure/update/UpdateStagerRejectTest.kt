package dev.mizarc.waystonewarps.infrastructure.update

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Everything that must NOT end up in the update folder, and the reason given instead of an exception. */
class UpdateStagerRejectTest {
    private val open = mutableListOf<StagerFixture>()
    private fun fx(trust: Trust = Trust.ALL, maxBytes: Long = 1_000_000, timeoutMillis: Long = 5_000) =
        StagerFixture(trust, maxBytes, timeoutMillis).also { open += it }

    @AfterTest
    fun closeAll() { open.forEach { it.close() } }

    private fun rejected(f: StagerFixture, reason: String?, expect: String) {
        assertNotNull(reason)
        assertTrue(expect in reason, "wanted '$expect' in '$reason'")
        assertTrue(f.files().none { it.endsWith(".jar") || it.endsWith(".part") }, f.files().toString())
    }

    @Test
    fun aWrongChecksumIsRejectedAndNothingIsLeftBehind() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        rejected(f, f.stager.stage(f.release(size = bytes.size.toLong(), sha = sha256Hex(byteArrayOf(1)))), "checksum")
    }

    @Test
    fun aFailedDownloadLeavesAnAlreadyStagedFileUntouched() {
        val f = fx()
        f.folder.mkdirs()
        File(f.folder, f.currentJar).writeText("old")
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes)
        f.stager.stage(f.release(size = bytes.size.toLong(), sha = "00"))
        assertEquals("old", File(f.folder, f.currentJar).readText())
        assertTrue(f.files().none { it.endsWith(".part") })
    }

    @Test
    fun aTruncatedBodyGivesAReasonAndLeavesNothing() {
        val f = fx()
        val bytes = jarBytes()
        f.server.serve("/a.jar", body = bytes, declaredLength = bytes.size + 500L)
        val reason = f.stager.stage(f.release(size = bytes.size.toLong()))
        assertNotNull(reason)
        assertTrue(f.files().none { it.endsWith(".part") || it.endsWith(".jar") }, f.files().toString())
    }

    @Test
    fun anEmptyBodyIsRejectedAsAWrongSize() {
        val f = fx()
        f.server.serve("/a.jar")
        rejected(f, f.stager.stage(f.release(size = 10)), "wrong size")
    }

    @Test
    fun aBodyThatIsNotAZipIsRejected() {
        val f = fx()
        val bytes = "not a zip at all".toByteArray()
        f.server.serve("/a.jar", body = bytes)
        rejected(f, f.stager.stage(f.release(size = bytes.size.toLong())), "not a WaystoneWarps jar")
    }

    @Test
    fun aZipWithoutAPluginYmlIsRejected() {
        val f = fx()
        val bytes = jarBytes(pluginYml = null)
        f.server.serve("/a.jar", body = bytes)
        rejected(f, f.stager.stage(f.release(size = bytes.size.toLong())), "not a WaystoneWarps jar")
    }

    @Test
    fun theJarOfAnotherPluginOrALongerNameIsRejected() {
        for (yml in listOf("name: OtherPlugin\n", "name: WaystoneWarpsEvil\n", "name: WaystoneWarps2\nmain: x\n", "main: x\n")) {
            val f = fx()
            val bytes = jarBytes(yml)
            f.server.serve("/a.jar", body = bytes)
            rejected(f, f.stager.stage(f.release(size = bytes.size.toLong())), "not a WaystoneWarps jar")
        }
    }

    @Test
    fun errorAnswersAreReportedAsAReasonNotThrown() {
        for (status in listOf(403, 404, 429, 500)) {
            val f = fx()
            f.server.serve("/a.jar", status = status)
            rejected(f, f.stager.stage(f.release(size = 10)), "answered $status")
        }
    }

    @Test
    fun aServerThatNeverAnswersEndsWithinTheRequestTimeout() {
        val f = fx(timeoutMillis = 400)
        f.server.hang("/a.jar")
        val reason = f.stager.stage(f.release(size = 10))
        assertNotNull(reason)
        assertTrue(f.files().none { it.endsWith(".part") })
    }

    @Test
    fun anOversizeDeclaredSizeIsRefusedBeforeAnyRequest() {
        val f = fx(maxBytes = 1000)
        f.server.serve("/a.jar", body = jarBytes())
        rejected(f, f.stager.stage(f.release(size = 1001)), "too large")
        assertEquals(0, f.server.requests.get())
    }

    @Test
    fun anOversizeBodyIsRefusedEvenWhenTheDeclaredSizeLies() {
        val f = fx(maxBytes = 1000)
        f.server.serve("/a.jar", body = ByteArray(5000) { 7 })
        rejected(f, f.stager.stage(f.release(size = 10)), "wrong size")
    }

    @Test
    fun anUntrustedAddressIsRefusedBeforeAnyRequest() {
        val f = fx(Trust.NOTHING)
        f.server.serve("/a.jar", body = jarBytes())
        rejected(f, f.stager.stage(f.release(size = 10)), "not on GitHub")
        assertEquals(0, f.server.requests.get())
    }

    @Test
    fun aRedirectToAnUntrustedAddressIsRefusedAndNothingIsStaged() {
        val f = fx(Trust.MAIN_ONLY)
        val bytes = jarBytes()
        f.other.serve("/real.jar", body = bytes)
        f.server.redirect("/a.jar", f.other.base + "/real.jar")
        rejected(f, f.stager.stage(f.release(size = bytes.size.toLong())), "redirected away")
    }

    @Test
    fun aReleaseWithoutAJarIsRefused() {
        val f = fx()
        val release = ReleaseInfo("v2.0", "2.0", "", listOf(ReleaseAsset("notes.txt", f.server.base + "/n.txt", 5, null)))
        rejected(f, f.stager.stage(release), "no .jar")
    }
}
