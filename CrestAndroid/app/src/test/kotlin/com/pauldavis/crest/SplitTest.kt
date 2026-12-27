// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class SplitTest {
    private val tabs = List(5) { Tab.web("https://example.com/$it") }
    private val start = Space(tabs = tabs)
    private val a = tabs[0].id
    private val b = tabs[1].id
    private val c = tabs[2].id
    private val d = tabs[3].id
    private val e = tabs[4].id

    @Test fun addingMembersKeepsTheIdAndEnforcesTheFourCardLimit() {
        val two = start.split(a,b)
        val three = two.split(a,c)
        val four = three.split(d,b)
        assertEquals(3, three.cards(a).size)
        assertEquals(4, four.cards(b).size)
        assertEquals(two.selected!!.splitId, four.tab(c)!!.splitId)
        assertEquals(four, four.split(b,e))
        assertEquals(four, four.split(a,b))
        assertEquals(d, four.selectedId)
        assertEquals(3, four.separate(c, false).cards(a).size)
        assertTrue(four.separate(d, true).tabs.none { it.splitId != null })
    }

    @Test fun joiningSplitsClosingACardAndExportingRetainValidGroups() {
        val four = start.split(a,b).split(c,d).split(b,c)
        val three = four.remove(setOf(b)).resizeSplit(d, listOf(180f, 240f, 310f))
        assertEquals(3, three.cards(a).size)
        assertNull(three.archive.single().tab.splitId)
        assertNull(three.archive.single().tab.splitWeight)
        val doc = WorkspaceDocument.snapshot(Session(spaces = listOf(three)))
        val copy = WorkspaceDocument.read(doc.json()).asSession()
        assertEquals(three.tabs, copy.active.tabs)
        assertEquals(1f, copy.active.cards(a).sumOf { it.splitWeight!!.toDouble() }.toFloat(), .001f)
        val last = three.remove(setOf(a, c))
        assertNull(last.tab(d)!!.splitWeight)
        assertNull(last.tab(d)!!.splitId)
    }

    @Test fun hingeGeometryDoesNotChangeTheStoredWidths() {
        val weights = listOf(2f, 1f, 1f)
        val fold = Hinge(true, 402f, 426f)
        val split = SplitPlan.measure(890f, 3, true, weights, fold)
        assertTrue(split.anchored)
        assertEquals(3, split.widths.size)
        assertEquals(395f, split.widths[0] + split.widths[1] + split.gaps.first(), .001f)
        assertEquals(433f, 890f - split.widths.last(), .001f)
        assertEquals(890f, split.widths.sum() + split.gaps.sum(), .001f)
        val restored = SplitPlan.measure(890f, 3, true, weights, fold.copy(separates = false))
        assertFalse(restored.anchored)
        assertEquals(restored.widths[1] * 2, restored.widths[0], .001f)
    }

    @Test fun narrowWindowsUseOneFocusedCardAndResizeOnlyMovesAdjacentEdges() {
        assertFalse(SplitPlan.measure(430f, 2, false).columns)
        assertFalse(SplitPlan.measure(540f, 4, true).columns)
        assertTrue(SplitPlan.measure(840f, 4, true).columns)
        val sizes = listOf(250f, 230f, 250f)
        assertEquals(listOf(314f,166f,250f), SplitPlan.resize(sizes, 0, 1000f))
        assertEquals(listOf(250f,166f,314f), SplitPlan.resize(sizes, 1, -1000f))
        val scaled = SplitPlan.measure(800f, 3, true, listOf(1f, 20f, 1f))
        assertTrue(scaled.widths.all { it >= SplitPlan.MIN_WIDTH })
        assertEquals(800f, scaled.widths.sum() + scaled.gaps.sum(), .001f)
        assertEquals(sizes, SplitPlan.resize(sizes, 1, Float.NaN))
    }
}
