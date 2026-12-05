package dev.mizarc.waystonewarps.application.actions.groups

import IconMeta
import dev.mizarc.waystonewarps.application.TestWarpGroups
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarpGroupActionsTest {
    private val admin = UUID.randomUUID()
    private val groups = TestWarpGroups()
    private val warps = TestWarpRepository()

    private fun group(name: String): WarpGroup = WarpGroup(UUID.randomUUID(), admin, name).also { groups.add(it) }

    // CreateWarpGroup

    @Test
    fun aBlankNameCreatesNothing() {
        assertEquals(CreateWarpGroupResult.NAME_BLANK, CreateWarpGroup(groups).execute(admin, "   "))
        assertTrue(groups.groups.isEmpty())
    }

    @Test
    fun theNameIsTrimmedBeforeItIsSaved() {
        assertEquals(CreateWarpGroupResult.SUCCESS, CreateWarpGroup(groups).execute(admin, "  Spawn  "))
        assertEquals(listOf("Spawn"), groups.getAll().map { it.name })
    }

    @Test
    fun aTakenNameIsRefusedEvenWithStraySpaces() {
        group("Spawn")
        assertEquals(CreateWarpGroupResult.NAME_TAKEN, CreateWarpGroup(groups).execute(admin, " Spawn "))
        assertEquals(1, groups.groups.size)
    }

    @Test
    fun theCreatorIconAndIconMetaAreKept() {
        val meta = IconMeta(potionTypeKey = "swiftness")
        CreateWarpGroup(groups).execute(admin, "Potions", "POTION", meta)
        val saved = groups.getByName("Potions")!!
        assertEquals(admin, saved.createdBy)
        assertEquals("POTION", saved.icon)
        assertEquals(meta, saved.iconMeta)
    }

    // RenameWarpGroup

    @Test
    fun renamingSavesTheTrimmedName() {
        val g = group("Old")
        assertEquals(RenameWarpGroupResult.SUCCESS, RenameWarpGroup(groups).execute(g.id, "  New "))
        assertEquals("New", groups.getById(g.id)!!.name)
    }

    @Test
    fun renamingRefusesBlankUnknownAndTakenNames() {
        val a = group("A")
        group("B")
        val rename = RenameWarpGroup(groups)
        assertEquals(RenameWarpGroupResult.NAME_BLANK, rename.execute(a.id, ""))
        assertEquals(RenameWarpGroupResult.NOT_FOUND, rename.execute(UUID.randomUUID(), "Whatever"))
        assertEquals(RenameWarpGroupResult.NAME_TAKEN, rename.execute(a.id, "B"))
        assertEquals("A", groups.getById(a.id)!!.name)
    }

    @Test
    fun aGroupCanBeRenamedToItsOwnNameWithoutBeingTakenByItself() {
        val a = group("A")
        assertEquals(RenameWarpGroupResult.SUCCESS, RenameWarpGroup(groups).execute(a.id, "A"))
    }

    // DeleteWarpGroup

    @Test
    fun deletingAGroupKeepsItsWarpsButTakesThemOutOfTheGroup() {
        val doomed = group("Doomed")
        val kept = group("Kept")
        val owner = UUID.randomUUID()
        val inDoomed = testWarp(owner).also { it.groupId = doomed.id; warps.add(it) }
        val inKept = testWarp(owner).also { it.groupId = kept.id; warps.add(it) }
        val ungrouped = testWarp(owner).also { warps.add(it) }

        DeleteWarpGroup(groups, warps).execute(doomed.id)

        assertNull(groups.getById(doomed.id))
        assertNotNull(warps.getById(inDoomed.id), "the waystone itself must survive")
        assertNull(warps.getById(inDoomed.id)!!.groupId)
        assertEquals(kept.id, warps.getById(inKept.id)!!.groupId)
        assertNull(warps.getById(ungrouped.id)!!.groupId)
        assertEquals(3, warps.warps.size)
    }

    @Test
    fun deletingAnUnknownGroupTouchesNothing() {
        val g = group("Real")
        val w = testWarp(UUID.randomUUID()).also { it.groupId = g.id; warps.add(it) }
        DeleteWarpGroup(groups, warps).execute(UUID.randomUUID())
        assertEquals(g.id, warps.getById(w.id)!!.groupId)
        assertEquals(1, groups.groups.size)
    }

    // GetAllWarpGroups

    @Test
    fun groupsComeBackSortedByName() {
        group("Charlie"); group("Alpha"); group("Bravo")
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), GetAllWarpGroups(groups).execute().map { it.name })
    }

    @Test
    fun noGroupsGivesAnEmptyList() {
        assertTrue(GetAllWarpGroups(groups).execute().isEmpty())
    }

    // UpdateWarpGroupIcon

    @Test
    fun theIconAndItsMetaAreReplaced() {
        val g = group("G")
        val meta = IconMeta(potionTypeKey = "swiftness")
        assertTrue(UpdateWarpGroupIcon(groups).execute(g.id, "POTION", meta))
        assertEquals("POTION", groups.getById(g.id)!!.icon)
        assertEquals(meta, groups.getById(g.id)!!.iconMeta)
    }

    @Test
    fun aNullIconGoesBackToTheDefaultAndDropsOldMeta() {
        val g = group("G")
        UpdateWarpGroupIcon(groups).execute(g.id, "POTION", IconMeta(potionTypeKey = "swiftness"))
        assertTrue(UpdateWarpGroupIcon(groups).execute(g.id, null))
        assertNull(groups.getById(g.id)!!.icon)
        assertEquals(IconMeta(), groups.getById(g.id)!!.iconMeta, "a diamond must not keep the old potion's data")
    }

    @Test
    fun updatingTheIconOfAMissingGroupReturnsFalse() {
        assertFalse(UpdateWarpGroupIcon(groups).execute(UUID.randomUUID(), "DIAMOND"))
    }
}
