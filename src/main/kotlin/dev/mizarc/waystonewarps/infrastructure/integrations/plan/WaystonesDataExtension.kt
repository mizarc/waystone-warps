package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import com.djrapitops.plan.extension.DataExtension
import com.djrapitops.plan.extension.ElementOrder
import com.djrapitops.plan.extension.annotation.NumberProvider
import com.djrapitops.plan.extension.annotation.PluginInfo
import com.djrapitops.plan.extension.annotation.StringProvider
import com.djrapitops.plan.extension.annotation.Tab
import com.djrapitops.plan.extension.annotation.TabInfo
import com.djrapitops.plan.extension.annotation.TabOrder
import com.djrapitops.plan.extension.annotation.TableProvider
import com.djrapitops.plan.extension.icon.Color
import com.djrapitops.plan.extension.icon.Family
import com.djrapitops.plan.extension.icon.Icon
import com.djrapitops.plan.extension.table.Table
import java.util.UUID

/**
 * The Waystones tab in Plan. Methods with a `UUID` parameter fill the player page, the others the server page. All
 * values come from [PlanData]; Plan calls these on its own threads, so nothing here may touch Bukkit.
 *
 * Every table has at most TWO columns. A table with 3+ columns makes Plan treat the extension as "wide", and its
 * dashboard then computes card width 18 for values + table and fails with "Invalid card width: 18".
 */
@PluginInfo(name = "Waystones", iconName = "map", iconFamily = Family.SOLID, color = Color.TEAL)
@TabInfo(tab = "Waystones", iconName = "map", elementOrder = [ElementOrder.VALUES, ElementOrder.TABLE])
@TabOrder("Waystones")
class WaystonesDataExtension(private val data: PlanData) : DataExtension {

    // ----- player page -----
    @NumberProvider(text = "Waystones owned", description = "Waystones this player owns", priority = 100,
        iconName = "cube", iconFamily = Family.SOLID, iconColor = Color.TEAL, showInPlayerTable = true)
    @Tab("Waystones")
    fun owned(playerUUID: UUID): Long = data.owned(playerUUID)

    @StringProvider(text = "Waystone limit", description = "How many waystones this player may own (last known value)",
        priority = 90, iconName = "lock", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun limit(playerUUID: UUID): String = data.limitText(playerUUID)

    @StringProvider(text = "Waystones left", description = "How many more waystones this player may place",
        priority = 80, iconName = "cube", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun remaining(playerUUID: UUID): String = data.remainingText(playerUUID)

    @NumberProvider(text = "Waystones discovered", description = "Waystones this player has discovered", priority = 70,
        iconName = "compass", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun discovered(playerUUID: UUID): Long = data.discovered(playerUUID)

    @NumberProvider(text = "Waystone teleports", description = "Teleports this player made", priority = 60,
        iconName = "globe", iconFamily = Family.SOLID, iconColor = Color.TEAL, showInPlayerTable = true)
    @Tab("Waystones")
    fun teleports(playerUUID: UUID): Long = data.teleports(playerUUID)

    @StringProvider(text = "Last waystone teleport", description = "When this player last used a waystone (UTC)",
        priority = 50, iconName = "clock", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun lastUse(playerUUID: UUID): String = data.lastUseText(playerUUID)

    @StringProvider(text = "Most used own waystone", description = "The player's own waystone with most teleports",
        priority = 40, iconName = "star", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun mostUsed(playerUUID: UUID): String = data.mostUsedText(playerUUID)

    // ----- server page -----
    @NumberProvider(text = "Waystones", description = "All waystones on the server", priority = 100,
        iconName = "cube", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun totalWaystones(): Long = data.totalWaystones()

    @NumberProvider(text = "Waystone teleports", description = "All teleports made with waystones", priority = 90,
        iconName = "globe", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun totalTeleports(): Long = data.totalTeleports()

    @NumberProvider(text = "Private waystones", description = "Waystones only their owner and trusted players can use",
        priority = 80, iconName = "lock", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun privateWaystones(): Long = data.privateWaystones()

    @NumberProvider(text = "Public waystones", description = "Waystones everyone can use", priority = 70,
        iconName = "users", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun publicWaystones(): Long = data.publicWaystones()

    @NumberProvider(text = "Global waystones", description = "Waystones listed for everyone, in every world",
        priority = 60, iconName = "globe", iconFamily = Family.SOLID, iconColor = Color.TEAL)
    @Tab("Waystones")
    fun globalWaystones(): Long = data.globalWaystones()

    @TableProvider(tableColor = Color.TEAL)
    @Tab("Waystones")
    fun mostUsedWaystones(): Table = build(
        Table.builder()
            .columnOne("Most used public waystones", icon("cube"))
            .columnTwo("Teleports", icon("globe")),
        data.topUsedRows())

    @TableProvider(tableColor = Color.TEAL)
    @Tab("Waystones")
    fun topOwners(): Table = build(
        Table.builder().columnOne("Most waystones owned", icon("users")).columnTwo("Waystones", icon("cube")),
        data.topOwnerRows())

    @TableProvider(tableColor = Color.TEAL)
    @Tab("Waystones")
    fun topUsers(): Table = build(
        Table.builder().columnOne("Most teleports", icon("users")).columnTwo("Teleports", icon("globe")),
        data.topUserRows())

    private fun icon(name: String): Icon = Icon.called(name).of(Family.SOLID).of(Color.TEAL).build()

    private fun build(factory: Table.Factory, rows: List<List<Any>>): Table {
        rows.forEach { factory.addRow(*it.toTypedArray()) }
        return factory.build()
    }
}
