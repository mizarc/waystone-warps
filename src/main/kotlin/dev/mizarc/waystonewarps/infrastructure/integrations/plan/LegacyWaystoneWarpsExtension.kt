package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import com.djrapitops.plan.extension.DataExtension
import com.djrapitops.plan.extension.ElementOrder
import com.djrapitops.plan.extension.annotation.PluginInfo
import com.djrapitops.plan.extension.annotation.Tab
import com.djrapitops.plan.extension.annotation.TabInfo
import com.djrapitops.plan.extension.annotation.TabOrder
import com.djrapitops.plan.extension.annotation.TableProvider
import com.djrapitops.plan.extension.icon.Color
import com.djrapitops.plan.extension.icon.Family
import com.djrapitops.plan.extension.icon.Icon
import com.djrapitops.plan.extension.table.Table

/**
 * Clean-up shim for servers that ran 1.9.0, when the Plan entry was called "Waystone Warps" and its "Most used public
 * waystones" table had 3 columns. Plan keeps that stored table (and its width) forever, and the dashboard then fails
 * with "Invalid card width: 18". [PlanIntegration] registers this only on the start that updates from 1.9.0 and
 * unregisters it a minute later. Plan replaces a stored table definition when a provider with the SAME plugin name and
 * SAME method name is registered again, so this registers it again with TWO columns and no rows. It shows nothing
 * useful. The names below must stay exactly as they were.
 */
@PluginInfo(name = "Waystone Warps", iconName = "map", iconFamily = Family.SOLID, color = Color.TEAL)
@TabInfo(tab = "Waystones", iconName = "map", elementOrder = [ElementOrder.TABLE])
@TabOrder("Waystones")
class LegacyWaystoneWarpsExtension : DataExtension {

    @TableProvider(tableColor = Color.TEAL)
    @Tab("Waystones")
    fun mostUsedWaystones(): Table = Table.builder()
        .columnOne("Moved to the Waystones entry", Icon.called("map").of(Family.SOLID).of(Color.TEAL).build())
        .columnTwo("Teleports", Icon.called("globe").of(Family.SOLID).of(Color.TEAL).build())
        .build()
}
