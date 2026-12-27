// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import android.view.KeyEvent.*
import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class CommandTargetsTest {
    private val first = Tab.web("https://example.com")
    private val other = Tab.web("https://www.iana.org/help/example-domains")
    private val last = Tab.web("https://example.org")
    private val start = Space(tabs = listOf(first, Tab(), other, last))

    @Test fun tabTraversalSkipsEmptyStartEntriesAndRespectsPlacement() {
        val tabs = start.place(last.id, Placement.Pinned).commandTabs
        assertEquals(listOf(last.id, first.id, other.id), tabs.map { it.id })
        assertEquals(first, tabs.neighbor(other, -1))
        assertEquals(last.id, tabs.neighbor(other, 1)!!.id)
        assertEquals(other, tabs.neighbor(tabs.first(), -1))
        assertNull(listOf(first).neighbor(first, 1))
        assertNull(emptyList<Tab>().neighbor(null, 1))
    }

    @Test fun numericShortcutsRespectActiveSpaceAndModifierKeys() {
        val s = Session(spaces = listOf(start)).addSpace(start.id)
        assertNull(shortcutTarget(s, Chord(KEYCODE_1)))
        val home = s.copy(activeId = start.id)
        assertEquals(start.id to first.id, shortcutTarget(home, Chord(KEYCODE_1)))
        assertEquals(start.id to last.id, shortcutTarget(home, Chord(KEYCODE_3)))
        assertNull(shortcutTarget(home, Chord(KEYCODE_4)))
        assertEquals(s.activeId to null, shortcutTarget(home, Chord(KEYCODE_2, META_CTRL_ON or META_ALT_ON)))
        assertNull(shortcutTarget(home, Chord(KEYCODE_1, META_SHIFT_ON)))
        assertNull(shortcutTarget(Session.privateSession(s.settings), Chord(KEYCODE_1)))
    }

    @Test fun keyboardAliasesSupportZoomAndTabsWithoutPlainTyping() {
        assertEquals(Chord(KEYCODE_EQUALS), normalizeChord(KEYCODE_PLUS, META_CTRL_ON or META_SHIFT_ON))
        assertEquals(Chord(KEYCODE_EQUALS), normalizeChord(KEYCODE_NUMPAD_ADD, META_CTRL_ON))
        assertEquals(Chord(KEYCODE_MINUS), normalizeChord(KEYCODE_NUMPAD_SUBTRACT, META_CTRL_ON))
        assertEquals(Chord(KEYCODE_TAB), normalizeChord(KEYCODE_PAGE_DOWN, META_CTRL_ON))
        assertEquals(Chord(KEYCODE_TAB, META_CTRL_ON or META_SHIFT_ON), normalizeChord(KEYCODE_PAGE_UP, META_CTRL_ON))
        assertNotEquals(Chord(KEYCODE_TAB), normalizeChord(KEYCODE_PAGE_DOWN, 0))
        assertNotEquals(Chord(KEYCODE_EQUALS), normalizeChord(KEYCODE_PLUS, META_SHIFT_ON))
    }

    @Test fun splitTraversalSkipsExistingMembersAndWrapsPastTheGuide() {
        val split = start.add(Tab.guide()).split(first.id, other.id)
        assertEquals(last, split.nextSplitTarget(first.id))
        assertEquals(first.id, split.nextSplitTarget(last.id)?.id)
        assertNull(split.split(first.id, last.id).nextSplitTarget(first.id))
        assertNull(split.nextSplitTarget("unknown"))
    }

    @Test fun movingCardsPreservesWidthsFocusAndUnrelatedTabs() {
        val split = start.split(first.id, last.id).resizeSplit(first.id, listOf(120f, 360f))
        val moved = split.moveCard(first.id, 1)
        assertEquals(listOf(last.id, first.id), moved.cards(first.id).map { it.id })
        assertEquals(first.id, moved.selectedId)
        assertEquals(other, moved.tabs[2])
        assertEquals(.25f, moved.cards(first.id)[0].splitWeight!!, .001f)
        assertEquals(split, moved.moveCard(first.id, -1))
        assertEquals(split, split.moveCard(first.id, -1))
        assertEquals(split, split.moveCard(first.id, 2))
        Session(spaces = listOf(moved)).validateNormal()
    }
}
