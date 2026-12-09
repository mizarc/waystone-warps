package dev.mizarc.waystonewarps.release

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Freezes the public API (api/ classes and events) against src/test/resources/api-signature.txt so a signature change is deliberate. */
class ApiSignatureTest {
    private val apiDir = File("src/main/kotlin/dev/mizarc/waystonewarps/api")
    private val golden = File("src/test/resources/api-signature.txt")

    @Test
    fun thePublicApiMatchesTheFrozenSignatureFile() {
        assertTrue(apiDir.isDirectory && golden.isFile, "run from the project folder; api dir and api-signature.txt must exist")
        val actual = ApiSignatureNormalizer.render(apiDir)
        val expected = golden.readText().replace("\r\n", "\n")
        val removed = expected.lines() - actual.lines().toSet()
        val added = actual.lines() - expected.lines().toSet()
        assertEquals(
            expected, actual,
            "The API changed. Removed: $removed Added: $added. Plugins built against 1.x break on a removed or changed line. " +
                "If this is intended (2.0.0 only), replace src/test/resources/api-signature.txt with the text of " +
                "ApiSignatureNormalizer.render(File(\"src/main/kotlin/dev/mizarc/waystonewarps/api\")), which is:\n$actual"
        )
    }

    @Test
    fun theSignatureFileListsEveryApiSourceFileAndIsNotEmpty() {
        val text = golden.readText()
        val files = apiDir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.map { it.relativeTo(apiDir).invariantSeparatorsPath }.toList()
        assertTrue(files.size >= 7, "expected the API class and 6 events, found $files")
        for (name in files) assertTrue("# $name\n" in text, "$name is not in api-signature.txt")
        assertTrue(text.lines().size > 30, "api-signature.txt looks empty")
    }

    @Test
    fun everyEventExtendsEventAndKeepsItsHandlerList() {
        val events = File(apiDir, "events").listFiles { f -> f.name.endsWith(".kt") }!!
        assertTrue(events.isNotEmpty())
        for (file in events) {
            val lines = ApiSignatureNormalizer.normalize(file.readText())
            assertTrue(lines.any { it.contains(") : Event()") }, "${file.name} must extend Event")
            assertTrue(lines.any { it.trim() == "override fun getHandlers(): HandlerList" }, "${file.name} lost getHandlers()")
            assertTrue(lines.any { it.trim() == "val handlerList" }, "${file.name} lost the static handlerList")
        }
    }

    @Test
    fun theNormalizerIgnoresCommentsBodiesImportsAndPrivateMembers() {
        val source = """
            package a.b
            import x.Y
            /** doc with fun fake(): Int */
            class Foo(
                val a: Int, // note
                private val b: String
            ) {
                fun bar(x: Int = 3): String {
                    val local = 1
                    return "x" + local
                }
                private fun hidden() {}
                internal val secret = 2
                val baz: Int = 5
            }
        """.trimIndent()
        assertEquals(
            listOf("package a.b", "class Foo(val a: Int, private val b: String)", " fun bar(x: Int = 3): String", " val baz: Int"),
            ApiSignatureNormalizer.normalize(source)
        )
    }

    private fun api(sig: String) = ApiSignatureNormalizer.normalize("class A {\n    $sig\n}")

    @Test
    fun theNormalizerSeesAChangedParameterOrReturnType() {
        val before = api("fun f(x: Int): String = \"\"")
        assertEquals(listOf("class A", " fun f(x: Int): String"), before)
        assertNotEquals(before, api("fun f(x: Long): String = \"\""))
        assertNotEquals(before, api("fun f(x: Int): String? = null"))
        assertNotEquals(before, api("fun g(x: Int): String = \"\""))
    }
}
