// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class FolderMovesTest {
    private val first = Folder(name = "Design", placement = Placement.Open)
    private val second = Folder(name = "Reference", placement = Placement.Open, expanded = false)
    private val nested = Folder(name = "Graphics", placement = Placement.Open, parentId = first.id)
    private val group = Folder(name = "Group", placement = Placement.Open, isGroup = true)
    private val saved = Folder(name = "Reading")
    private val tabs = List(7) { Tab.web("https://example.org/" + it) }
    private val root = Space(tabs = tabs, folders = listOf(first, nested, saved, second, group))
        .place(tabs[2].id, Placement.Saved, saved.id)
        .place(tabs[5].id, Placement.Pinned)
        .place(tabs[1].id, Placement.Open, first.id)
        .place(tabs[3].id, Placement.Open, nested.id)
        .place(tabs[4].id, Placement.Open, second.id)

    @Test fun nestingAndLiftingPreserveDescendantsAndTabIdentity() {
        val inside = root.drop(first.id, second.id)
        assertEquals(second.id, inside.folders.find { it.id == first.id }?.parentId)
        assertTrue(inside.folders.first { it.id == second.id }.expanded)
        assertEquals(first.id, inside.folders.find { it.id == nested.id }?.parentId)
        assertEquals(root.tabs, inside.tabs)
        val parent = visibleRows(inside.changeFolder(second.id) { it.copy(expanded = false) })
            .filterIsInstance<BoardRow.FolderRow>().first { it.key == second.id }
        assertEquals(3, parent.tabCount)
        val outside = inside.liftFolder(first.id)
        assertNull(outside.folders.find { it.id == first.id }?.parentId)
        val rows = visibleRows(outside).filterIsInstance<BoardRow.FolderRow>().map { it.key }
        assertEquals(listOf(saved.id, second.id, first.id, nested.id, group.id), rows)
        Session(spaces = listOf(outside)).validateNormal()
    }

    @Test fun invalidFolderDropsNeverCreateCyclesOrReclassifySavedTabs() {
        for (target in listOf(nested.id, first.id, saved.id, group.id, DROP_SAVED, DROP_PINS, newId(), tabs[1].id)) {
            assertEquals(root, root.drop(first.id, target))
        }
        assertEquals(root, root.drop(first.id, nested.id, DropPosition.Before))
        assertEquals(root, root.drop(first.id, nested.id, DropPosition.After))
        assertEquals(root, root.drop(saved.id, DROP_OPEN))
        val open = root.drop(nested.id, DROP_OPEN)
        assertNull(open.folders.find { it.id == nested.id }?.parentId)
        assertEquals(root.tabs, open.tabs)
        Session(spaces = listOf(open)).validateNormal()
    }

    @Test fun edgeReorderAndMenuArrowsSkipUnrelatedSectionsAndLevels() {
        fun siblings(s: Space) = s.folders.filter { it.parentId == null && it.placement == Placement.Open }.map { it.id }
        val moved = root.drop(first.id, second.id, DropPosition.After)
        assertEquals(listOf(second.id, first.id, group.id), siblings(moved))
        assertEquals(siblings(moved), siblings(root.shiftFolder(first.id, 1)))
        assertEquals(siblings(root), siblings(moved.shiftFolder(first.id, -1)))
        assertEquals(siblings(root), siblings(moved.drop(first.id, second.id, DropPosition.Before)))
        assertEquals(root, root.shiftFolder(nested.id, 1))
        assertEquals(root, root.shiftFolder(saved.id, -1))
        assertEquals(root, root.shiftFolder(first.id, -1))
        assertEquals(root, root.shiftFolder(group.id, 1))
    }

    @Test fun navigationUsesSidebarOrderEvenForCollapsedFoldersAndInterleavedSplits() {
        val split = root.split(tabs[0].id, tabs[6].id)
        val expected = listOf(5,2,3,1,4,0,6).map { tabs[it].id }
        assertEquals(expected, split.commandTabs.map { it.id })
        val shown = split.changeFolder(second.id) { it.copy(expanded = true) }
        assertEquals(expected.drop(1), visibleRows(shown).filterIsInstance<BoardRow.TabRow>().map { it.key })
        assertEquals(expected, shown.styleSplit(split.selected!!.splitId!!) { it.copy(collapsed = true) }.commandTabs.map { it.id })
    }
}
