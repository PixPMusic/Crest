// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class TabSelectionTest {
    private val pages = List(5) { Tab.web("https://example.org/$it", "Page $it") }
    private val first = pages[0].id
    private val second = pages[1].id
    private val third = pages[2].id
    private val ids = setOf(second, first)
    private val folder = Folder(name = "Reading", placement = Placement.Open)
    private val space = Space(tabs = pages + listOf(Tab.guide(), Tab()))
    private val pair = space.combine(ids)
    private val key = pair.selected!!.splitId!!
    private val custom = pair.styleSplit(key) { it.copy(title = "Standards") }

    @Test fun selectAllResolvesOnlyCurrentWebTabsAndStaleBatchesDoNothing() {
        assertEquals(pages.map { it.id }, space.webIds.toList())
        assertEquals(pages.take(2), space.members(ids))
        val stale = ids + newId()
        assertTrue(space.members(stale).isEmpty())
        assertEquals(space, space.fileTabs(stale, Placement.Pinned))
        assertEquals(space, space.newTabFolder(stale, folder))
        assertEquals(space, space.combine(stale))
        assertEquals(space, space.combine(space.webIds))
        assertEquals(space, space.duplicateTabs(stale, true))
        assertEquals(space, space.unloadTabs(stale))
        assertEquals(space, space.fileTabs(ids, Placement.Open, folder))
    }

    @Test fun movingAllCardsPreservesAGroupAndPartialFilingDetachesOnlyChosenCards() {
        val filed = custom.newTabFolder(ids, folder)
        assertEquals(2, filed.cards(first).size)
        assertTrue(filed.cards(first).all { it.folderId == folder.id })
        assertEquals(custom.splitStyles, filed.splitStyles)
        val trio = filed.split(first, third)
        val partial = trio.fileTabs(setOf(first), Placement.Saved)
        assertEquals(2, partial.cards(third).size)
        assertEquals(Placement.Saved, partial.tab(first)!!.placement)
        assertNull(partial.tab(first)!!.folderId)
        assertNull(partial.tab(first)!!.splitId)
        assertEquals(pages.first().url, partial.tab(first)!!.root)
        val pinned = partial.fileTabs(setOf(second, third), Placement.Pinned)
        assertTrue(pinned.splitStyles.isEmpty())
        assertTrue(pinned.tabs.all { it.splitId == null })
        Session(spaces = listOf(pinned)).validateNormal()
    }

    @Test fun combinedBatchCopiesSavedTabsAndRestrictsMembership() {
        val original = space.place(first, Placement.Pinned).place(second, Placement.Saved)
            .changeTab(first) { it.copy(lastUsed = 0L, asleep = true) }
        val split = original.combine(ids + third)
        assertEquals(3, split.cards(split.selectedId!!).size)
        assertEquals(original.tab(first), split.tab(first))
        assertEquals(original.tab(second), split.tab(second))
        assertEquals(split, split.combine(setOf(third, pages[4].id)))
        val separate = split.separateGroups(setOf(third))
        assertTrue(separate.tabs.all { it.splitId == null && it.splitWeight == null })
    }

    @Test fun movingSelectedTabsAcrossSpacesPreservesOnlyCompleteGroupsAndNoArchive() {
        val origin = custom.newTabFolder(ids, folder)
        val target = Space()
        val start = Session(spaces = listOf(origin, target))
        val moved = start.moveTabs(ids, target.id)
        assertTrue(moved.active.archive.isEmpty() && moved.active.splitStyles.isEmpty())
        assertTrue(moved.spaces.last().cards(first).all { it.folderId == null })
        assertEquals(custom.splitStyles, moved.spaces.last().splitStyles)
        assertEquals(2, moved.spaces.last().cards(first).size)
        moved.validateNormal()
        val partial = start.moveTabs(setOf(second), target.id)
        assertTrue(partial.spaces.all { it.splitStyles.isEmpty() })
        assertNull(partial.active.tab(first)?.splitId)
        assertNull(partial.spaces.last().tab(second)?.splitId)
        assertEquals(start, start.moveTabs(ids, newId()))
        assertEquals(start, start.moveTabs(ids, origin.id))
        val privateTarget = Session.privateSession(Preferences()).active
        val mixed = start.copy(spaces = start.spaces + privateTarget)
        assertEquals(mixed, mixed.moveTabs(ids, privateTarget.id))
    }

    @Test fun duplicationAndUnloadDoNotArchiveOrAliasTheOriginals() {
        val copies = custom.duplicateTabs(ids, true)
        assertEquals(pages.take(2).map { it.url }, copies.tabs.take(2).map { it.url })
        assertTrue(copies.tabs.take(2).all { it.id !in ids && it.splitId == null && !it.keepLoaded })
        val unloaded = custom.unloadTabs(ids)
        assertTrue(unloaded.archive.isEmpty() && unloaded.splitStyles.isEmpty())
        assertTrue(unloaded.members(ids).all { it.asleep && it.splitId == null })
        assertNull(unloaded.selectedId)
        assertFalse(unloaded.select(first).selected!!.asleep)
        Session(spaces = listOf(copies)).validateNormal()
    }
}
