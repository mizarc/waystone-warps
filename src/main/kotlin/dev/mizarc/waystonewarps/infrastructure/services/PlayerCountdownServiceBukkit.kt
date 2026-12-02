package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.PlayerCountdownService
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import org.bukkit.Bukkit
import org.bukkit.boss.BarColor
import org.bukkit.boss.BarStyle
import org.bukkit.boss.BossBar
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap


class PlayerCountdownServiceBukkit(
    private val scheduler: PlatformScheduler,
    private val localizationProvider: LocalizationProvider,
    private val playerAttributeService: PlayerAttributeService,
    private val configService: ConfigService
) : PlayerCountdownService {
    private val activeCountdowns = ConcurrentHashMap<UUID, Task>()
    private val activeBossBars = ConcurrentHashMap<UUID, BossBar>()

    override fun startCountdown(playerId: UUID, warp: Warp) {
        val player = Bukkit.getPlayer(playerId) ?: return

        // Create boss bar countdown if specified in config
        val bossBar = if (configService.bossBarEnabled()) {
            Bukkit.createBossBar(
                localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.FEEDBACK_TELEPORT_PENDING,
                    warp.name
                ),
                BarColor.GREEN,
                BarStyle.SOLID
            ).apply { progress = 1.0 }
        } else null

        // Make countdown run on the player's own thread, tidying up if they log off
        val totalTicks = playerAttributeService.getTeleportTimer(playerId) * 20
        var passedTicks = 0
        val countdown = scheduler.runForEntityTimer(player, 1L, 1L, onRetired = { cancelCountdown(playerId) }) { handle ->
            // cancel if player goes offline
            if (!player.isOnline) {
                bossBar?.removeAll()
                handle.cancel()
                return@runForEntityTimer
            }

            passedTicks += 1
            val progress = 1 - (passedTicks.toDouble() / totalTicks.toDouble())
            // check if countdown is done
            if (progress < 0) {
                bossBar?.removeAll()
                handle.cancel()
                return@runForEntityTimer
            }
            bossBar?.progress = progress
        }

        // show bossbar if enabled
        bossBar?.addPlayer(player)

        activeCountdowns.put(player.uniqueId, countdown)?.cancel()
        bossBar?.let { activeBossBars[player.uniqueId] = it }
    }

    override fun cancelCountdown(playerId: UUID) {
        val countdown = activeCountdowns.remove(playerId) ?: return
        countdown.cancel()
        activeBossBars.remove(playerId)?.removeAll()
    }
}
