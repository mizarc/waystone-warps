package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Calls that must not appear in `src/main` because they break on Folia or block the server thread: the legacy Bukkit scheduler
 * (it does not exist on Folia; use PlatformScheduler or the Paper region/entity/async schedulers), `Thread.sleep` and hand-made
 * threads or executors (the only thread of ours is the database writer). Comments and string literals are stripped before
 * matching, so a mention in a KDoc or a log text is fine. Reads the sources from the project folder like [ConsistencyTest].
 */
class ForbiddenApiTest {
    private class Rule(val name: String, val pattern: Regex, val allowedIn: Set<String>, val fix: String, val examples: List<String>)

    private val rules = listOf(
        Rule(
            "legacy Bukkit scheduler",
            Regex("\\bgetScheduler\\s*\\(|\\b(?:server|Bukkit)\\.scheduler\\b|\\bBukkitScheduler\\b|\\bBukkitRunnable\\b|" +
                "\\brunTask(?:Later|Timer)?(?:Asynchronously)?\\s*\\(|\\bschedule(?:Sync|Async)(?:Delayed|Repeating)Task\\b"),
            emptySet(),
            "use PlatformScheduler, or the Paper entity / region / async scheduler (all work on Folia)",
            listOf("Bukkit.getScheduler().runTask(plugin, r)", "server.scheduler.runTaskLater(p, r, 5)", "object : BukkitRunnable() {}",
                "Bukkit.scheduler.scheduleSyncDelayedTask(p, r)", "runTaskTimerAsynchronously(p, r, 1, 1)")
        ),
        Rule(
            "Thread.sleep",
            Regex("\\bThread\\.sleep\\s*\\(|\\bTimeUnit\\.[A-Z_]+\\.sleep\\s*\\("),
            setOf("DatabaseWriter.kt"),
            "never sleep on a server or region thread; schedule a delayed task instead",
            listOf("Thread.sleep(5)", "TimeUnit.SECONDS.sleep(1)")
        ),
        Rule(
            "own thread, timer or executor",
            Regex("\\bThread\\s*\\(|\\bExecutors\\.|\\bTimer\\s*\\(|\\bForkJoinPool\\b|\\bCompletableFuture\\.(?:run|supply)Async\\b"),
            setOf("DatabaseWriter.kt"),
            "only the database writer owns a thread; use PlatformScheduler.runAsync for other background work",
            listOf("Thread(Runnable { work() }).start()", "Executors.newFixedThreadPool(2)", "val t = Timer(true)",
                "CompletableFuture.runAsync { work() }", "CompletableFuture.supplyAsync { 1 }")
        )
    )

    private val sources: List<Pair<File, String>> by lazy {
        val root = File("src/main/kotlin")
        assertTrue(root.isDirectory, "src/main/kotlin not found; the tests must run from the project folder")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it to stripCommentsAndStrings(it.readText()) }.toList()
    }

    @Test
    fun theScanSeesTheWholeCodeBase() {
        assertTrue(sources.size > 100, "found only ${sources.size} source files, the scan is probably broken")
        for (name in rules.flatMap { it.allowedIn }.toSet()) {
            assertTrue(sources.any { it.first.name == name }, "$name is on an allow-list but no longer exists: update ForbiddenApiTest")
        }
    }

    @Test
    fun noForbiddenCallOutsideItsAllowList() {
        for (rule in rules) {
            val hits = sources.filter { it.first.name !in rule.allowedIn }.flatMap { (file, code) ->
                code.lines().mapIndexedNotNull { i, line -> if (rule.pattern.containsMatchIn(line)) "${file.path}:${i + 1}: ${line.trim()}" else null }
            }
            assertTrue(hits.isEmpty(), "${rule.name} (${rule.fix}):\n" + hits.joinToString("\n"))
        }
    }

    @Test
    fun everyRuleMatchesItsOwnExamples() {
        // A typo in a pattern would make the rule match nothing and the test above pass for the wrong reason
        for (rule in rules) for (example in rule.examples) {
            assertTrue(rule.pattern.containsMatchIn(stripCommentsAndStrings(example)), "${rule.name} does not match '$example'")
        }
    }

    @Test
    fun theAllowedFilesReallyUseTheirAllowance() {
        // If the writer stopped using a thread / sleep the allow-list entry is stale: tighten it
        for (rule in rules) for (name in rule.allowedIn) {
            val used = sources.any { it.first.name == name && rule.pattern.containsMatchIn(it.second) }
            assertTrue(used, "${rule.name}: $name is allow-listed but no longer uses it, remove it from the allow-list")
        }
    }

    @Test
    fun strippingRemovesCommentsAndStringsButKeepsLineNumbers() {
        val code = "val a = 1 // Thread.sleep(1)\n/* BukkitRunnable\n   Thread(x) */\nval b = \"runTask(\"\nval c = '\"'\nval d = \"\"\"Thread.sleep(\n\"\"\"\nThread.sleep(2)\n"
        val out = stripCommentsAndStrings(code)
        assertEquals(code.count { it == '\n' }, out.count { it == '\n' }, "line count changed")
        val hits = out.lines().withIndex().filter { Regex("Thread\\.sleep|BukkitRunnable|runTask|Thread\\s*\\(").containsMatchIn(it.value) }
        assertEquals(listOf(8), hits.map { it.index + 1 }, "only the real call on line 8 may remain")
    }

    companion object {
        private val TOKEN = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])'|/\\*[\\s\\S]*?\\*/|//[^\\n]*")

        /** Replaces comments with nothing and string / char literals with empty ones, keeping every newline. */
        internal fun stripCommentsAndStrings(source: String): String = TOKEN.replace(source) { m ->
            val text = m.value
            val newlines = "\n".repeat(text.count { it == '\n' })
            when {
                text.startsWith("/*") || text.startsWith("//") -> newlines
                text.startsWith("\"\"\"") -> "\"\"" + newlines
                text.startsWith("\"") -> "\"\""
                else -> "''"
            }
        }
    }
}
