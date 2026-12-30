// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class SharedPinsTest {
    private val pin = Tab.web("https://work.example/").copy(placement = Placement.Pinned)
    private val local = Tab.web("https://client.example/").copy(placement = Placement.Pinned)
    private val open = Tab.web("https://example.org/")
    private val primary = Space(tabs = listOf(pin))
    private val child = Space(parentId = primary.id, tabs = listOf(open, local))
    private val sibling = Space(parentId = primary.id)
    private val other = Space()
    private val session = Session(spaces = listOf(primary, child, sibling, other), activeId = child.id)

    @Test fun sharedSelectionAndEditsBelongToOneGroup() {
        val edited = session.change(child.id) { it.select(pin.id).changeTab(pin.id) { t -> t.copy(alias = "Team") } }
        assertEquals(child.id, edited.activeId)
        assertEquals("Team", edited.active.selected?.alias)
        assertEquals("Team", edited.viewedSpace(primary.id)?.selected?.alias)
        assertEquals("Team", edited.viewedSpace(sibling.id)?.pins?.single()?.alias)
        assertNull(edited.viewedSpace(other.id)?.tab(pin.id))
        assertEquals(1, edited.spaces.count { it.tab(pin.id) != null })
        edited.validateNormal()
        assertThrows(IllegalArgumentException::class.java) {
            edited.change(other.id) { it.copy(selectedId = pin.id) }.validateNormal()
        }
    }

    @Test fun pinningAndUnpinningFromDifferentSubSpacesTransfersOwnership() {
        val promoted = session.change(child.id) { it.place(open.id, Placement.Pinned) }
        assertEquals(listOf(pin.id, open.id), promoted.viewedSpace(sibling.id)!!.pins.map { it.id })
        assertEquals(open.id, promoted.active.selected?.id)
        assertEquals(listOf(local), promoted.spaces.single { it.id == child.id }.tabs)
        promoted.validateNormal()
        val unpinned = promoted.change(sibling.id) { it.select(open.id).place(open.id, Placement.Open) }
        assertNull(unpinned.active.selectedId)
        assertEquals(open.id, unpinned.viewedSpace(sibling.id)?.selected?.id)
        assertNull(unpinned.viewedSpace(primary.id)?.tab(open.id))
        assertEquals(1, unpinned.spaces.count { it.tab(open.id) != null })
        unpinned.validateNormal()
    }

    @Test fun separatePinsSurviveSharingAndExport() {
        val separate = session.change(child.id) { it.select(pin.id) }.separatePinnedTabs(sibling.id, true)
        assertNull(separate.active.selectedId)
        val reopened = sessionJson.fromJson(sessionJson.toJson(separate), Session::class.java)
        reopened.validateNormal()
        assertNull(reopened.active.selectedId)
        assertEquals(listOf(local), separate.active.pins)
        assertTrue(separate.viewedSpace(sibling.id)!!.pins.isEmpty())
        val restored = WorkspaceDocument.read(WorkspaceDocument.snapshot(separate).json().byteInputStream()).asSession()
        assertEquals(listOf(local), restored.viewedSpace(child.id)!!.pins)
        val shared = restored.separatePinnedTabs(child.id, false)
        assertEquals(listOf(pin), shared.viewedSpace(child.id)!!.pins)
        assertEquals(listOf(local), shared.separatePinnedTabs(primary.id, true).viewedSpace(child.id)!!.pins)
    }

    @Test fun upgradingWithALocalPinSelectedPreservesItWithoutDuplicatingSharedPins() {
        val previous = session.copy(spaces = listOf(primary, child.copy(selectedId = local.id)))
        val json = sessionJson.toJson(previous).replace(",\"separatesPinnedTabs\":false", "")
        val restored = sessionJson.fromJson(json, Session::class.java)
        restored.validateNormal()
        assertEquals(listOf(pin), restored.active.pins)
        assertNull(restored.active.selected)
        assertEquals(local, restored.separatePinnedTabs(child.id, true).active.selected)
        assertEquals(json, sessionJson.toJson(restored).replace(",\"separatesPinnedTabs\":false", ""))
    }

    @Test fun closingAndRestoringFromAChildUpdatesEveryViewer() {
        val selected = session.change(sibling.id) { it.select(pin.id) }
        val closed = selected.change(child.id) { it.remove(setOf(pin.id)) }
        assertNull(closed.viewedSpace(sibling.id)?.selectedId)
        assertNull(closed.viewedSpace(primary.id)?.selectedId)
        assertTrue(closed.active.pins.isEmpty())
        closed.validateNormal()
        val reopened = closed.change(child.id) { it.restore(pin.id) }
        assertEquals(pin.id, reopened.viewedSpace(sibling.id)?.pins?.single()?.id)
        assertEquals(pin.id, reopened.active.selected?.id)
        reopened.validateNormal()
    }

    @Test fun movingAnAlreadySharedPinDoesNotRemoveItOrResetSelection() {
        val selected = session.change(child.id) { it.select(pin.id) }
        assertSame(selected, selected.moveTab(pin.id, sibling.id))
        val moved = selected.moveTabs(setOf(pin.id, open.id), sibling.id)
        assertEquals(pin.id, moved.active.selected?.id)
        assertNotNull(moved.viewedSpace(sibling.id)?.tab(open.id))
        assertNull(moved.active.tab(open.id))
        moved.validateNormal()
    }
}
