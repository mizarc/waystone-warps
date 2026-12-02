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

    override fun refund(playerId: UUID, cost: PaymentCost) {
        val player = Bukkit.getPlayer(playerId) ?: return
        when (cost.type) {
            CostType.ITEM -> giveItems(player, cost)
            CostType.MONEY -> economy?.depositPlayer(player, cost.amount)
            CostType.XP -> player.giveExpLevels(cost.wholeAmount)
        }
    }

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
