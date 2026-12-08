package dev.mizarc.waystonewarps.interaction.localization

import dev.mizarc.waystonewarps.application.TestWaystoneStats
import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class MessageTemplateResolverTest {
    private val id = UUID.randomUUID()
    private val stats = TestWaystoneStats().also { it.owned[id] = 3; it.limits[id] = -1 }
    private val own = WaystonePlaceholders(stats)
    private var online = true
    private val externalValues = mutableMapOf("player_name" to "Sam", "tricky" to "it's {x}")
    private val external = ExternalPlaceholders { _, token -> externalValues[token] }

    private fun resolver(withOwn: Boolean = true, withExternal: Boolean = true) = MessageTemplateResolver(
        own = if (withOwn) own else null,
        external = if (withExternal) external else null,
        isOnline = { online }
    )

    @Test fun ownTokensResolveWithPrefixAnyCase() {
        assertEquals("3 of unlimited", resolver().resolve(id, "%waystones_owned% of %WAYSTONES_Limit%", false))
    }

    @Test fun externalTokensResolveAndUnknownStaysLiteral() {
        assertEquals("Hi Sam %nope% %waystones_nope%", resolver().resolve(id, "Hi %player_name% %nope% %waystones_nope%", false))
    }

    @Test fun ownWinsOverExternal() {
        externalValues["waystones_owned"] = "999"
        assertEquals("3", resolver().resolve(id, "%waystones_owned%", false))
    }

    @Test fun escapesOnlyWhenAsked() {
        assertEquals("it's {x}", resolver().resolve(id, "%tricky%", false))
        assertEquals("it''s '{'x'}'", resolver().resolve(id, "%tricky%", true))
    }

    @Test fun offlineNullPlayerNoPercentAndNoSourcesAreUntouched() {
        online = false
        assertEquals("%player_name%", resolver().resolve(id, "%player_name%", false))
        online = true
        assertEquals("%player_name%", resolver().resolve(null, "%player_name%", false))
        assertEquals("plain {0}", resolver().resolve(id, "plain {0}", true))
        assertEquals("%player_name%", resolver(withOwn = false, withExternal = false).resolve(id, "%player_name%", false))
    }

    @Test fun ownOnlyDoesNotTouchExternalTokens() {
        assertEquals("%player_name% 3", resolver(withExternal = false).resolve(id, "%player_name% %waystones_owned%", false))
    }
}
