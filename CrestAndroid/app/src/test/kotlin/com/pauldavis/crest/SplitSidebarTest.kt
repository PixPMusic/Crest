// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class SplitSidebarTest {
    private val one = Tab.web("https://example.org").copy(keepLoaded = true)
    private val two = Tab.web("https://www.iana.org/help/example-domains")
    private val three = Tab.web("https://example.com")
    private val four = Tab.web("https://www.w3.org/standards/")
    private val folder = Folder(name = "Reading", placement = Placement.Open)
    private val space = Space(tabs = listOf(one, two, three, four), folders = listOf(folder))
    private val pair = space.split(one.id, three.id)
    private val id = pair.selected!!.splitId!!
    private val style = SplitStyle("Research", emoji = "🌊", tint = 0x439bc5)
    private val styled = pair.styleSplit(id) { style }

    @Test fun rowsStayTogetherAndCollapseShowsOnlyTheFocusedMember() {
        fun shown(s: Space) = visibleRows(s).filterIsInstance<BoardRow.TabRow>().filter { it.group != null }
        val entries = visibleRows(styled)
        assertEquals(1, entries.filterIsInstance<BoardRow.SplitRow>().size)
        val heading = entries.indexOfFirst { it is BoardRow.SplitRow }
        assertEquals(listOf(one.id, three.id), entries.subList(heading + 1, heading + 3).map { it.key })
        val members = shown(styled)
        assertEquals(1, members.first().depth)
        assertTrue(members.last().tail)
        val collapsed = styled.styleSplit(id) { it.copy(collapsed = true) }
        assertEquals(one.id, shown(collapsed).single().key)
        assertEquals(three.id, shown(collapsed.select(three.id)).single().key)
        assertTrue(shown(collapsed.select(four.id)).isEmpty())
        assertEquals(listOf(one.id, three.id), shown(collapsed.styleSplit(id) { style }).map { it.key })
    }

    @Test fun splittingSavedAndPinnedTabsLeavesOriginalShortcutsInPlace() {
        val saved = space.place(one.id, Placement.Pinned).place(two.id, Placement.Saved)
        val split = saved.split(one.id, two.id)
        assertEquals(saved.tab(one.id), split.tab(one.id))
        assertEquals(saved.tab(two.id), split.tab(two.id))
        assertEquals(space.tabs.size + 2, split.tabs.size)
        assertEquals(one.url, split.selected!!.url)
        assertNotEquals(one.id, split.selectedId)
        val copies = split.cards(split.selectedId!!)
        assertTrue(copies.all { it.placement == Placement.Open && it.root == null && !it.keepLoaded })
        assertEquals(listOf(one.url, two.url), copies.map { it.url })
        Session(spaces = listOf(split)).validateNormal()
    }

    @Test fun fileAndDragGroupKeepMembersAndStableIdentity() {
        val filed = styled.fileTab(one.id, folder)
        val moved = filed.moveSplit(id, four.id)
        assertEquals(listOf(two.id, four.id, one.id, three.id), moved.tabs.map { it.id })
        assertTrue(moved.cards(one.id).all { it.folderId == null && it.splitId == id })
        val back = moved.place(two.id, Placement.Open, folder.id).moveSplit(id, two.id)
        assertTrue(back.cards(one.id).all { it.folderId == folder.id })
        assertEquals(style, back.splitStyles[id])
        assertEquals(filed, filed.moveSplit(id, three.id))
        assertTrue(filed.split(one.id, four.id).cards(four.id).all { it.folderId == folder.id })
    }

    @Test fun movingInsideASplitKeepsWidthsAndDraggingOutClearsStaleChoices() {
        val sizes = listOf(.2f, .5f, .3f)
        val group = styled.split(one.id, four.id).resizeSplit(one.id, sizes)
        val changed = group.reorder(one.id, four.id)
        assertEquals(listOf(three.id, four.id, one.id), changed.cards(one.id).map { it.id })
        assertEquals(sizes, changed.cards(one.id).map { it.splitWeight })
        assertEquals(style, changed.splitStyles[id])
        val left = changed.reorder(one.id, two.id)
        assertNull(left.tab(one.id)?.splitId)
        assertNull(left.tab(one.id)?.splitWeight)
        assertEquals(2, left.cards(three.id).size)
        assertTrue(left.separate(three.id, true).splitStyles.isEmpty())
    }

    @Test fun closingASplitIsReversibleUntilOneOfItsTabsHasBeenRestored() {
        val ids = setOf(one.id, three.id)
        val closed = styled.remove(ids)
        assertTrue(closed.splitStyles.isEmpty())
        assertEquals(styled, closed.restoreSplit(styled, id))
        val newer = closed.select(two.id).changeTab(four.id) { it.copy(alias = "Standards") }
        val result = newer.restoreSplit(styled, id)
        assertEquals("Standards", result.tab(four.id)!!.label)
        assertEquals(style, result.splitStyles[id])
        val partial = closed.restore(three.id)
        assertEquals(partial, partial.restoreSplit(styled, id))
        assertEquals(closed, closed.restoreSplit(styled, newId()))
    }

    @Test fun choicesRoundTripAcrossExportAndRemapToImportedGroup() {
        val doc = WorkspaceDocument.snapshot(Session(spaces = listOf(styled)))
        val parsed = WorkspaceDocument.read(doc.json()).asSession()
        assertEquals(style, parsed.active.splitStyles[id])
        assertTrue(parsed.active.tab(one.id)!!.keepLoaded)
        val fresh = parsed.importCopies().single()
        assertFalse(id in fresh.splitStyles)
        assertEquals(style, fresh.splitStyles[fresh.selected!!.splitId])
        val invalid = styled.styleSplit(id) { it.copy(tint = -1) }
        assertThrows(IllegalArgumentException::class.java) { Session(spaces = listOf(invalid)).validateNormal() }
        val merged = styled.split(two.id, four.id).split(one.id, two.id)
        assertEquals(mapOf(id to style), merged.splitStyles)
        assertEquals(4, merged.cards(two.id).size)
    }
}
