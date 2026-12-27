// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class TabSwipeTest {
    private val pin = Tab.web("https://example.org").copy(placement = Placement.Pinned)
    private val saved = Tab.web("https://example.net").copy(placement = Placement.Saved, asleep = true)
    private val first = Tab.web("https://www.w3.org")
    private val last = Tab.web("https://example.com")

    @Test fun swipeCrossesTheEndOfASplitButNeverEntersAnotherSpace() {
        val group = newId()
        val a = first.copy(splitId = group)
        val b = last.copy(splitId = group)
        val tail = Tab.web("https://www.iana.org")
        val space = Space(tabs = listOf(a, b, tail, pin, saved), splitStyles = mapOf(group to SplitStyle(collapsed = true)))
        assertEquals(TabNeighbors(null, saved), space.swipeNeighbors(pin.id))
        assertEquals(TabNeighbors(pin, a), space.swipeNeighbors(saved.id))
        assertEquals(TabNeighbors(saved, b), space.swipeNeighbors(a.id))
        assertEquals(TabNeighbors(a, tail), space.swipeNeighbors(b.id))
        assertEquals(TabNeighbors(b, null), space.swipeNeighbors(tail.id))
        assertTrue(space.tab(saved.id)!!.asleep)
    }

    @Test fun hiddenFolderContentsAreSkippedEvenWhenTheActiveTabIsInside() {
        val root = Folder(expanded = false)
        val inner = Folder(parentId = root.id)
        val hidden = saved.copy(folderId = inner.id)
        val space = Space(tabs = listOf(pin, hidden, first, last), folders = listOf(root, inner))
        assertEquals(TabNeighbors(null, first), space.swipeNeighbors(pin.id))
        assertEquals(TabNeighbors(pin, first), space.swipeNeighbors(hidden.id))
        assertEquals(TabNeighbors(pin, last), space.swipeNeighbors(first.id))
        val open = space.changeFolder(root.id) { it.copy(expanded = true) }
        assertEquals(TabNeighbors(pin, first), open.swipeNeighbors(hidden.id))
        assertEquals(hidden, open.swipeNeighbors(first.id).previous)
    }

    @Test fun thereIsNoPhantomStartPageOrWraparound() {
        val empty = Space()
        assertEquals(TabNeighbors(null, null), empty.swipeNeighbors(empty.selectedId!!))
        val space = empty.add(first)
        assertEquals(TabNeighbors(null, first), space.swipeNeighbors(empty.selectedId!!))
        assertEquals(TabNeighbors(null, null), space.swipeNeighbors(first.id))
    }

    @Test fun deliberateSwipeOrFlickAdvancesOnceAndAReversalCancels() {
        assertTrue(TabSwipe.horizontal(-30f, 18f))
        assertFalse(TabSwipe.horizontal(25f, 24f))
        assertEquals(0, TabSwipe.step(.49f, 0f))
        assertEquals(1, TabSwipe.step(.50f, 0f))
        assertEquals(-1, TabSwipe.step(-.2f, -2f))
        assertEquals(0, TabSwipe.step(.4f, -9f))
        assertEquals(0, TabSwipe.step(0f, 6f))
        assertEquals(0, TabSwipe.step(Float.NaN, 0f))
        assertEquals(1, TabSwipe.step(4f, 10f))
    }

    @Test fun boundariesResistEquallyInBothDirections() {
        assertEquals(-1f, TabSwipe.travel(-2f, true), .0001f)
        assertEquals(.54f, TabSwipe.travel(.54f, true), .0001f)
        val edge = TabSwipe.travel(.5f, false)
        assertTrue(edge > 0 && edge < TabSwipe.BOUNDARY)
        assertEquals(-edge, TabSwipe.travel(-.5f, false), .0001f)
        assertTrue(TabSwipe.travel(25f, false) < TabSwipe.BOUNDARY)
        assertEquals(0f, TabSwipe.travel(Float.POSITIVE_INFINITY, false), 0f)
    }
}
