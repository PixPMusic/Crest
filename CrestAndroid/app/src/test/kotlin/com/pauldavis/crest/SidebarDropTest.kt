// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class SidebarDropTest {
    private val a = Tab.web("https://example.org")
    private val b = Tab.web("https://example.com")
    private val c = Tab.web("https://www.w3.org")
    private val d = Tab.web("https://www.iana.org")
    private val e = Tab.web("https://example.net")
    private val folder = Folder(name = "Read", placement = Placement.Open, expanded = false)
    private val saved = Folder(name = "Notes")
    private val start = Space(tabs = listOf(a,b,c,d,e), folders = listOf(folder,saved))

    @Test fun pinSaveAndOpenDoNotCreateOrArchiveTabs() {
        val pinned = start.drop(a.id, DROP_PINS)
        assertEquals(Placement.Pinned, pinned.selected!!.placement)
        assertEquals(a.url, pinned.selected!!.root)
        val next = pinned.changeTab(a.id) { it.copy(url = "https://example.org/next") }.drop(a.id, DROP_SAVED)
        assertEquals(Placement.Saved, next.selected!!.placement)
        assertEquals(a.url, next.selected!!.root)
        val open = next.drop(a.id, DROP_OPEN)
        assertNull(open.selected!!.root)
        assertEquals(Placement.Open, open.selected!!.placement)
        assertEquals(start.webIds, open.webIds)
        assertTrue(open.archive.isEmpty())
    }

    @Test fun dropIntoCollapsedFolderShowsItemAndSurvivesSessionRoundTripRules() {
        val filed = start.drop(a.id, folder.id)
        assertEquals(folder.id, filed.selected!!.folderId)
        assertTrue(filed.folders.first().expanded)
        val moved = filed.drop(a.id, saved.id)
        assertEquals(Placement.Saved, moved.selected!!.placement)
        assertEquals(a.url, moved.selected!!.root)
        val pin = moved.drop(b.id, DROP_PINS).drop(a.id, b.id)
        assertNull(pin.selected!!.folderId)
        assertEquals(Placement.Pinned, pin.selected!!.placement)
        assertEquals(listOf(b.id, a.id), pin.tabs.take(2).map { it.id })
        Session(spaces = listOf(pin)).validateNormal()
    }

    @Test fun draggingOneMemberOutOfASplitKeepsTheOthersTogether() {
        val split = start.split(a.id,b.id).split(a.id,c.id)
        val outside = split.drop(b.id, folder.id)
        assertEquals(folder.id, outside.tab(b.id)?.folderId)
        assertNull(outside.tab(b.id)?.splitId)
        assertEquals(listOf(a.id, c.id), outside.cards(a.id).map { it.id })
        val group = outside.selected!!.splitId!!
        val filed = outside.drop(group, folder.id)
        assertTrue(filed.cards(c.id).all { it.folderId == folder.id })
        assertEquals(filed, filed.drop(group, DROP_PINS))
        assertEquals(filed, filed.drop(group, saved.id))
        assertTrue(filed.drop(group, DROP_OPEN).cards(c.id).all { it.folderId == null })
    }

    @Test fun dropOneCardOnAnotherHeaderMovesOnlyThatCardAndExpandsTheTarget() {
        val two = start.split(a.id,b.id).split(a.id, c.id).split(d.id,e.id)
        val source = two.tab(a.id)!!.splitId!!
        val target = two.tab(e.id)!!.splitId!!
        val named = two.styleSplit(source) { it.copy(title = "Left") }
            .styleSplit(target) { it.copy(title = "Right", collapsed = true) }
        val moved = named.drop(b.id, target)
        assertEquals(source, moved.tab(c.id)!!.splitId)
        assertEquals(target, moved.tab(b.id)!!.splitId)
        assertEquals(listOf(a.id, c.id), moved.cards(a.id).map { it.id })
        assertEquals(listOf(b.id, d.id, e.id), moved.cards(d.id).map { it.id })
        assertEquals("Left", moved.splitStyles[source]?.title)
        assertEquals("Right", moved.splitStyles[target]?.title)
        assertEquals(false, moved.splitStyles[target]?.collapsed)
        assertEquals(named.selectedId, moved.selectedId)
        assertEquals(moved, moved.drop(b.id, target))
        Session(spaces = listOf(moved)).validateNormal()
    }

    @Test fun fullDestinationLeavesSourceGroupAndSelectionUntouched() {
        val f = Tab.web("https://www.ietf.org")
        val source = start.add(f).split(a.id, b.id).split(c.id, d.id).split(e.id,f.id).split(c.id, e.id)
        val destination = source.tab(c.id)!!.splitId!!
        assertEquals(4, source.cards(d.id).size)
        assertEquals(source, source.drop(a.id, destination))
    }

    @Test fun droppingOnSplitHeaderHonorsCapacityAndIgnoresStaleDestinations() {
        val pair = start.split(a.id,b.id)
        val group = pair.selected!!.splitId!!
        val four = pair.drop(c.id, group).drop(d.id, group)
        assertEquals(4, four.cards(b.id).size)
        assertEquals(a.id, four.selectedId)
        assertEquals(four, four.drop(e.id, group))
        assertEquals(four, four.drop(e.id, newId()))
        assertEquals(four, four.drop(newId(), e.id))
        assertEquals(four, four.drop(group, group))
        assertEquals(four, four.drop(group, b.id))
    }
}
