package dev.mizarc.waystonewarps.infrastructure.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OverridePathTest {
    @Test
    fun aRelativeYamlPathIsKeptWithForwardSlashes() {
        assertEquals("overrides/platform_replace_blocks.yml", OverridePath.clean("overrides/platform_replace_blocks.yml"))
        assertEquals("overrides/platform_replace_blocks.yml", OverridePath.clean("  overrides\\platform_replace_blocks.yml "))
        assertEquals("blocks.yaml", OverridePath.clean("blocks.yaml"))
    }

    @Test
    fun anythingThatCouldLeaveThePluginFolderIsRefused() {
        assertNull(OverridePath.clean(null))
        assertNull(OverridePath.clean(""))
        assertNull(OverridePath.clean("../config.yml"))
        assertNull(OverridePath.clean("overrides/../../x.yml"))
        assertNull(OverridePath.clean("/etc/x.yml"))
        assertNull(OverridePath.clean("\\\\server\\share\\x.yml"))
        assertNull(OverridePath.clean("C:/x.yml"))
        assertNull(OverridePath.clean("overrides//x.yml"))
    }

    @Test
    fun onlyYamlFilesAreAccepted() {
        assertNull(OverridePath.clean("overrides/platform_replace_blocks.txt"))
        assertNull(OverridePath.clean("overrides/"))
        assertNull(OverridePath.clean("overrides"))
    }
}
