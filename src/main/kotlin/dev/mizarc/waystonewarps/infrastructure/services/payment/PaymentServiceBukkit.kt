package dev.mizarc.waystonewarps.infrastructure.services.payment

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import net.milkbowl.vault.economy.Economy
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID

class PaymentServiceBukkit(private val economy: Economy?) : PaymentService {
    override fun canAfford(playerId: UUID, cost: PaymentCost): Boolean {
        val player = Bukkit.getPlayer(playerId) ?: return false
        return when (cost.type) {
            CostType.ITEM -> countItems(player, cost) >= cost.wholeAmount
            CostType.MONEY -> economy?.has(player, cost.amount) == true
            CostType.XP -> player.level >= cost.amount
        }
    }

    override fun charge(playerId: UUID, cost: PaymentCost): Boolean {
        val player = Bukkit.getPlayer(playerId) ?: return false
        if (!canAfford(playerId, cost)) return false
        when (cost.type) {
            CostType.ITEM -> removeItems(player, cost)
            CostType.MONEY -> economy?.withdrawPlayer(player, cost.amount)
            CostType.XP -> player.giveExpLevels(-cost.wholeAmount)
        }
        return true
    }

    override fun canAffordXpPoints(playerId: UUID, points: Int): Boolean {
        val player = Bukkit.getPlayer(playerId) ?: return false
        return points > 0 && pointsAt(player.level, player.exp) >= points
    }

    override fun chargeXpPoints(playerId: UUID, points: Int): Boolean {
        val player = Bukkit.getPlayer(playerId) ?: return false
        if (!canAffordXpPoints(playerId, points)) return false
        player.giveExp(-points, false)
        return true
    }

    override fun isOnline(playerId: UUID): Boolean = Bukkit.getPlayer(playerId) != null

    override fun refund(playerId: UUID, cost: PaymentCost) {
        val player = Bukkit.getPlayer(playerId) ?: return
        when (cost.type) {
            CostType.ITEM -> giveItems(player, cost)
            CostType.MONEY -> economy?.depositPlayer(player, cost.amount)
            CostType.XP -> {
                val points = cost.xpPoints
                if (points != null) player.giveExp(points, false) else player.giveExpLevels(cost.wholeAmount)
            }
        }
    }

    override fun xpPointsForLevels(playerId: UUID, levels: Int): Int {
        val player = Bukkit.getPlayer(playerId) ?: return 0
        val level = player.level
        val target = (level - levels).coerceAtLeast(0)
        return pointsAt(level, player.exp) - pointsAt(target, player.exp)
    }

    /** Total experience points of a player on [level] with [progress] (0 to 1) of the way to the next one. */
    private fun pointsAt(level: Int, progress: Float): Int {
        val atLevel = when {
            level <= 16 -> level * level + 6 * level
            level <= 31 -> (2.5 * level * level - 40.5 * level + 360).toInt()
            else -> (4.5 * level * level - 162.5 * level + 2220).toInt()
        }
        val toNext = when {
            level <= 15 -> 2 * level + 7
            level <= 30 -> 5 * level - 38
            else -> 9 * level - 158
        }
        return atLevel + Math.round(progress * toNext)
    }

    override fun hasEconomy(): Boolean = economy != null

    override fun formatMoney(amount: Double): String {
        return economy?.format(amount) ?: String.format("%.2f", amount)
    }

    private fun countItems(player: Player, cost: PaymentCost): Int {
        return player.inventory.contents.filterNotNull().filter { CostItems.matches(it, cost) }.sumOf { it.amount }
    }

    private fun removeItems(player: Player, cost: PaymentCost) {
        var remaining = cost.wholeAmount
        for (item in player.inventory.contents.filterNotNull()) {
            if (remaining <= 0) break
            if (!CostItems.matches(item, cost)) continue
            val taken = minOf(item.amount, remaining)
            item.amount -= taken
            remaining -= taken
        }
    }

    private fun giveItems(player: Player, cost: PaymentCost) {
        var remaining = cost.wholeAmount
        val stackSize = CostItems.material(cost).maxStackSize
        while (remaining > 0) {
            val amount = minOf(remaining, stackSize)
            val leftovers = player.inventory.addItem(CostItems.create(cost, amount))
            leftovers.values.forEach { player.world.dropItem(player.location, it) }
            remaining -= amount
        }
    }
}
