package dev.mizarc.waystonewarps.bukkitcp.payment

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.payment.CostItems
import dev.mizarc.waystonewarps.infrastructure.services.payment.PendingRefundsYaml
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import org.bukkit.Material
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Needs Bukkit's YamlConfiguration and Material on the test classpath (see CLAUDE.md, bukkitcp). */
class PendingRefundsYamlTest {
    private val dir: File = Files.createTempDirectory("ww-refunds").toFile()
    private val file = File(dir, "pending-refunds.yml")
    private val severe = mutableListOf<String>()
    private val log: Logger = Logger.getAnonymousLogger().apply {
        useParentHandlers = false
        addHandler(object : Handler() {
            override fun publish(record: LogRecord) { if (record.level == Level.SEVERE) severe += record.message }
            override fun flush() {}
            override fun close() {}
        })
    }
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()
    private fun store(f: File = file) = PendingRefundsYaml(f, log)
    private fun money(amount: Double) = PaymentCost(CostType.MONEY, "", null, amount)

    @AfterTest
    fun cleanUp() { dir.deleteRecursively() }

    @Test
    fun entriesComeBackInOrderOnceAndThenTheFileForgetsThem() {
        val s = store()
        s.add(a, money(1.0)); s.add(a, money(2.0))
        assertEquals(listOf(1.0, 2.0), s.take(a).map { it.amount })
        assertTrue(s.take(a).isEmpty())
        assertTrue(store().take(a).isEmpty(), "a fresh reader sees nothing either")
    }

    @Test
    fun takingForOnePlayerLeavesTheOthersEntries() {
        val s = store()
        s.add(a, money(1.0)); s.add(b, money(9.0))
        s.take(a)
        assertEquals(listOf(9.0), store().take(b).map { it.amount })
    }

    @Test
    fun noFileMeansNothingToTake() {
        assertTrue(store().take(a).isEmpty())
    }

    @Test
    fun hostileTextSurvivesTheYamlRoundTrip() {
        val models = listOf("a:b", "x #y", "q\"uote", "é:ü", "- dash", "[brackets]", "{braces}", "'single'", "key: value")
        val s = store()
        models.forEach { s.add(a, PaymentCost(CostType.ITEM, "DIAMOND", it, 3.0)) }
        assertEquals(models, store().take(a).map { it.itemModel })
    }

    @Test
    fun aBadEntryIsSkippedAndTheGoodOnesAreKept() {
        val good = PaidCosts.encode(PaymentCost(CostType.ITEM, "DIAMOND", null, 2.0))
        file.writeText("$a:\n- garbage\n- '$good'\n- 'MONEY|||-4|'\n")
        assertEquals(listOf(2.0), store().take(a).map { it.amount })
    }

    @Test
    fun anUnreadableFileIsNeverOverwrittenAndTheRefundIsLogged() {
        val text = "this: is: not: [valid"
        file.writeText(text)
        val s = store()
        s.add(a, money(5.0))
        assertEquals(text, file.readText())
        assertTrue(s.take(a).isEmpty())
        assertTrue(severe.any { "NOT saved" in it && "$a" in it }, severe.toString())
    }

    @Test
    fun aFileThatCannotBeWrittenIsLoggedAndNeverThrows() {
        val asFolder = File(dir, "folder.yml").also { it.mkdirs() }
        store(asFolder).add(a, money(1.0))
        assertTrue(severe.isNotEmpty())
    }

    @Test
    fun anUnknownItemNameFallsBackToAnEnderPearlAndNamesAreCaseSensitive() {
        fun material(name: String) = CostItems.material(PaymentCost(CostType.ITEM, name, null, 1.0))
        assertEquals(Material.DIAMOND, material("DIAMOND"))
        assertEquals(Material.ENDER_PEARL, material("NOT_A_THING"))
        assertEquals(Material.ENDER_PEARL, material("diamond"))
    }
}
