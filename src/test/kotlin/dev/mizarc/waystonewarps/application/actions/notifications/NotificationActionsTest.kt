package dev.mizarc.waystonewarps.application.actions.notifications

import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationActionsTest {
    private val repo = TestNotifications()
    private val warp = UUID.randomUUID()
    private val player = UUID.randomUUID()
    private val other = UUID.randomUUID()

    @Test
    fun cyclingVisitsEveryModeAndComesBackToTheStart() {
        repo.setMode(player, NotificationMode.BOTH)
        val cycle = CycleNotificationMode(repo)
        val seen = (1..4).map { cycle.execute(player) }
        assertEquals(
            listOf(NotificationMode.ACTION_BAR, NotificationMode.CHAT, NotificationMode.NONE, NotificationMode.BOTH),
            seen
        )
    }

    @Test
    fun cyclingSavesTheNewModeAndLeavesOtherPlayersAlone() {
        repo.setMode(player, NotificationMode.CHAT)
        repo.setMode(other, NotificationMode.CHAT)
        assertEquals(NotificationMode.NONE, CycleNotificationMode(repo).execute(player))
        assertEquals(NotificationMode.NONE, GetNotificationMode(repo).execute(player))
        assertEquals(NotificationMode.CHAT, GetNotificationMode(repo).execute(other))
    }

    @Test
    fun cyclingNeverTouchesAnyWaystonesOwnSwitch() {
        repo.setEnabled(warp, player, true)
        repeat(5) { CycleNotificationMode(repo).execute(player) }
        assertTrue(repo.isEnabledFor(warp, player))
    }

    @Test
    fun theWaystoneSwitchTogglesOnThenOffAndReportsTheNewState() {
        val toggle = ToggleDiscoveryNotification(repo)
        val isEnabled = IsDiscoveryNotificationEnabled(repo)
        assertFalse(isEnabled.execute(warp, player))
        assertTrue(toggle.execute(warp, player))
        assertTrue(isEnabled.execute(warp, player))
        assertFalse(toggle.execute(warp, player))
        assertFalse(isEnabled.execute(warp, player))
    }

    @Test
    fun theWaystoneSwitchIsPerWaystoneAndPerPlayer() {
        val otherWarp = UUID.randomUUID()
        ToggleDiscoveryNotification(repo).execute(warp, player)
        val isEnabled = IsDiscoveryNotificationEnabled(repo)
        assertFalse(isEnabled.execute(warp, other))
        assertFalse(isEnabled.execute(otherWarp, player))
    }

    @Test
    fun muteSilencesBothChannelsAndOtherModesKeepTheirOwn() {
        assertEquals(listOf(true, true), NotificationMode.BOTH.let { listOf(it.sendsChat, it.sendsActionBar) })
        assertEquals(listOf(false, true), NotificationMode.ACTION_BAR.let { listOf(it.sendsChat, it.sendsActionBar) })
        assertEquals(listOf(true, false), NotificationMode.CHAT.let { listOf(it.sendsChat, it.sendsActionBar) })
        assertEquals(listOf(false, false), NotificationMode.NONE.let { listOf(it.sendsChat, it.sendsActionBar) })
    }

    @Test
    fun theRealDefaultForAPlayerWhoNeverChoseIsTheActionBar() {
        assertEquals(NotificationMode.ACTION_BAR, NotificationMode.DEFAULT)
    }
}
