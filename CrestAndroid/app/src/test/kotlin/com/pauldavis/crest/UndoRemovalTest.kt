// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class UndoRemovalTest {
    private val a = Tab.web("https://example.org")
    private val b = Tab.web("https://example.com")
    private val c = Tab.web("https://www.w3.org")
    private val guide = Tab.guide()
    private val folder = Folder(name = "Research", placement = Placement.Open)
    private val base = Space(tabs = listOf(a,guide,b,c), folders = listOf(folder))
        .place(a.id, Placement.Open, folder.id).split(a.id, c.id).resizeSplit(a.id, listOf(.33f, .67f))
    private val group = base.selected!!.splitId!!
    private val space = base.styleSplit(group) { it.copy(title = "First pair", tint = 0x4491ab) }

    @Test fun bulkRemovalPreservesTheEntireUndoAndExistingArchive() {
        val tabs = List(501) { Tab.web("https://example.org/$it") }
        val ids = tabs.mapTo(hashSetOf()) { it.id }
        val before = Space(tabs = tabs, selectedId = tabs.first().id, archive = listOf(Archived(a)))
        val cleared = before.remove(ids)
        assertEquals(502, cleared.archive.size)
        assertEquals(before, cleared.undoRemoval(before, ids))
    }

    @Test fun oneCardRestoresPositionStyleAndWidthsWithoutReplacingPageChanges() {
        val ids = setOf(a.id)
        val closed = space.remove(ids)
        val undo = closed.undoRemoval(space, ids)
        assertEquals(space, undo)
        val changed = closed.changeTab(c.id) { it.copy(title = "New title", url = "https://www.w3.org/standards/") }
        val next = changed.undoRemoval(space, ids)
        assertEquals("New title", next.tab(c.id)!!.title)
        assertEquals(.67f, next.tab(c.id)!!.splitWeight!!, .001f)
        assertEquals(group, next.tab(c.id)!!.splitId)
        assertEquals(space.splitStyles, next.splitStyles)
        Session(spaces = listOf(next)).validateNormal()
    }

    @Test fun clearAndBatchActionsRestoreCompleteAndPartialSplits() {
        for (ids in listOf(setOf(a.id,b.id,c.id), setOf(b.id,c.id), setOf(a.id,c.id), setOf(guide.id))) {
            val removed = space.remove(ids, "Cleared")
            assertEquals(space, removed.undoRemoval(space, ids))
        }
        val cleared = space.clear(keepCurrent = true)
        assertEquals(space, cleared.undoRemoval(space, setOf(b.id,c.id)))
    }

    @Test fun subsequentFilingAndFocusWinOverTheSnackbar() {
        val ids = setOf(a.id)
        val later = space.remove(ids).place(c.id, Placement.Pinned).select(b.id).ungroup(folder.id)
        val undo = later.undoRemoval(space, ids)
        assertEquals(Placement.Pinned, undo.tab(c.id)!!.placement)
        assertEquals(b.id, undo.selectedId)
        assertNull(undo.tab(a.id)!!.folderId)
        assertNull(undo.tab(a.id)!!.splitId)
        assertTrue(undo.splitStyles.isEmpty())
        Session(spaces = listOf(undo)).validateNormal()
    }

    @Test fun staleUndoCannotRecreateADeletedOrAlreadyRestoredRecord() {
        val ids = setOf(a.id)
        val closed = space.remove(ids)
        val restored = closed.restore(a.id)
        val erased = closed.copy(archive = emptyList())
        assertEquals(restored, restored.undoRemoval(space, ids))
        assertEquals(erased, erased.undoRemoval(space, ids))
        assertEquals(closed, closed.undoRemoval(space.copy(id = newId()), ids))
        val privateSpace = space.copy(privateMode = true)
        assertEquals(privateSpace.remove(ids), privateSpace.remove(ids).undoRemoval(privateSpace, ids))
    }
}
