package dev.mizarc.waystonewarps.infrastructure.services.payment

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PendingRefunds
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.logging.Logger

/**
 * Keeps pending refunds in `pending-refunds.yml` in the plugin folder, one list per player. Each entry is written the
 * same way a waystone stores what was paid for it (see [PaidCosts]). The file is rewritten on every change, which is
 * rare, so a crash can't lose more than the change in progress.
 */
class PendingRefundsYaml(private val file: File, private val logger: Logger) : PendingRefunds {
    private val lock = Any()

    override fun add(playerId: UUID, cost: PaymentCost) {
        synchronized(lock) {
            val encoded = PaidCosts.encode(cost)
            try {
                val yaml = YamlConfiguration.loadConfiguration(file)
                val key = playerId.toString()
                yaml.set(key, yaml.getStringList(key) + encoded)
                yaml.save(file)
            } catch (e: IOException) {
                // Written to the log in full, so an admin can still pay it back by hand
                logger.severe("Could not save a pending refund for $playerId ($encoded): $e")
            }
        }
    }

    override fun take(playerId: UUID): List<PaymentCost> {
        return synchronized(lock) {
            if (!file.exists()) return@synchronized emptyList()
            val yaml = YamlConfiguration.loadConfiguration(file)
            val key = playerId.toString()
            if (!yaml.contains(key)) return@synchronized emptyList()
            val costs = yaml.getStringList(key).mapNotNull { PaidCosts.decode(it) }
            yaml.set(key, null)
            try {
                yaml.save(file)
            } catch (e: IOException) {
                // Not removed from the file, so the player is not paid twice for a failed save: give nothing now
                logger.severe("Could not update pending refunds for $playerId: $e")
                return@synchronized emptyList()
            }
            costs
        }
    }
}
