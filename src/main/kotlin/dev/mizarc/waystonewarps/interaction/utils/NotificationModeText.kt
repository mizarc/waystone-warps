package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys

/** The localization key holding this mode's display name. */
fun NotificationMode.nameKey(): String = when (this) {
    NotificationMode.BOTH -> LocalizationKeys.MENU_NOTIFICATION_MODE_BOTH
    NotificationMode.ACTION_BAR -> LocalizationKeys.MENU_NOTIFICATION_MODE_ACTION_BAR
    NotificationMode.CHAT -> LocalizationKeys.MENU_NOTIFICATION_MODE_CHAT
    NotificationMode.NONE -> LocalizationKeys.MENU_NOTIFICATION_MODE_NONE
}

/** The icons.yml key holding this mode's icon. */
fun NotificationMode.iconKey(): String = when (this) {
    NotificationMode.BOTH -> "user.notifications.all"
    NotificationMode.ACTION_BAR -> "user.notifications.actionbar"
    NotificationMode.CHAT -> "user.notifications.chat"
    NotificationMode.NONE -> "user.notifications.muted"
}
