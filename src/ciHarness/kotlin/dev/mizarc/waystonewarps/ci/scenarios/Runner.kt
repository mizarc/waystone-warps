package dev.mizarc.waystonewarps.ci.scenarios

import org.bukkit.plugin.Plugin
import java.util.logging.Level

/**
 * Entry point, created by the Java shell through reflection. Prints the grep-able lines checked by ci/harness_check.py:
 * CI-HARNESS PLAN <ids>, then CI-HARNESS PASS <id> or CI-HARNESS FAIL <id>: <why> per scenario, then CI-HARNESS DONE pass=a fail=b.
 */
class Runner(private val plugin: Plugin, private val which: String) : Runnable {
    private fun say(text: String) = plugin.logger.info(text)

    override fun run() {
        val picked = if (which == "all") Scenarios.all else Scenarios.all.filter { it.id == which }
        if (picked.isEmpty()) {
            say("CI-HARNESS PLAN none")
            say("CI-HARNESS FAIL $which: there is no such scenario")
            say("CI-HARNESS DONE pass=0 fail=1")
            return
        }
        say("CI-HARNESS PLAN " + picked.joinToString(" ") { it.id })
        val ctx = Ctx(plugin)
        Thread({ work(ctx, picked) }, "ww-ci-harness").apply { isDaemon = true }.start()
    }

    private fun work(ctx: Ctx, picked: List<Scenario>) {
        var pass = 0
        var fail = 0
        for (scenario in picked) {
            try {
                scenario.run(ctx, scenario.spot)
                say("CI-HARNESS PASS ${scenario.id}")
                pass++
            } catch (t: Throwable) {
                val why = (if (t is Fail) t.message else t.toString())?.replace('\n', ' ') ?: t.toString()
                say("CI-HARNESS FAIL ${scenario.id}: $why")
                if (t !is Fail) plugin.logger.log(Level.INFO, "CI-HARNESS detail for ${scenario.id}", t)
                fail++
            } finally {
                ctx.cleanup(listOf(scenario.spot))
            }
        }
        say("CI-HARNESS DONE pass=$pass fail=$fail")
    }
}
