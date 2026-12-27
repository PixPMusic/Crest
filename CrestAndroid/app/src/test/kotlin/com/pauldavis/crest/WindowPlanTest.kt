// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class WindowPlanTest {
    @Test fun phoneAndShortLandscapeKeepCompactChrome() {
        assertEquals(Layout.Compact, WindowPlan.measure(443f, 994f, false, null).layout)
        assertEquals(Layout.Compact, WindowPlan.measure(900f, 394f, false, null).layout)
        assertEquals(Layout.Compact, WindowPlan.measure(550f, 600f, true, null).layout)
    }

    @Test fun flatInnerDisplayLeavesRoomForPage() {
        val p = WindowPlan.measure(851f, 883f, false, null)
        assertEquals(Layout.Expanded, p.layout)
        assertTrue(p.sidebar in 300f..310f)
        assertTrue(p.wide && !p.separated)
        assertEquals(360f, WindowPlan.measure(1560f, 950f, true, null).sidebar, 0f)
    }

    @Test fun offCenterHingeReservesThePhysicalGapOnEitherSide() {
        val hinge = Hinge(true, 386f, 402f)
        val left = WindowPlan.measure(860f, 900f, false, hinge)
        val right = WindowPlan.measure(860f, 900f, true, hinge)
        assertEquals(Layout.Book, left.layout)
        assertEquals(380f, left.sidebar, 0f)
        assertEquals(452f, right.sidebar, 0f)
        assertEquals(860f, left.sidebar + right.sidebar + left.gap, 0f)
        assertTrue(right.separated && right.right)
        assertFalse(left.right)
    }

    @Test fun horizontalTabletopKeepsControlsBelowCrease() {
        val p = WindowPlan.measure(670f, 820f, true, Hinge(false, 395f, 395f))
        assertEquals(Layout.Tabletop, p.layout)
        assertEquals(419f, p.sidebar, 0f)
        assertEquals(12f, p.gap, 0f)
        assertFalse(p.right)
    }

    @Test fun resizingLeavesAUsableDetailAndNeverOverridesAHinge() {
        assertEquals(264f, WindowPlan.measure(900f, 820f, false, null, 140f).sidebar, .001f)
        assertEquals(340f, WindowPlan.measure(700f, 850f, true, null, 450f).sidebar, .001f)
        assertEquals(340f, WindowPlan.measure(720f, 850f, false, null, 340f).sidebar, .001f)
        assertEquals(404f, WindowPlan.measure(820f, 920f, true, Hinge(true, 410f, 410f), 300f).sidebar, .001f)
        assertEquals(0f, WindowPlan.measure(399f, 850f, true, null, 340f).sidebar, .001f)
    }

    @Test fun bookDialogsAreCenteredOnOneSideOfAnAsymmetricHinge() {
        val w = 861f
        val hinge = Hinge(true, 401f, 418f)
        for (right in listOf(false, true)) {
            val p = WindowPlan.measure(w, 811f, right, hinge)
            for (onSidebar in listOf(false, true)) {
                val center = w/2 + p.offsetForModal(w, onSidebar)
                val half = p.widthForModal(w, onSidebar) / 2
                if (right == onSidebar) {
                    assertEquals(424f, center - half, .01f)
                    assertEquals(w, center + half, .01f)
                } else {
                    assertEquals(0f, center - half, .01f)
                    assertEquals(395f, center + half, .01f)
                }
            }
        }
    }

    @Test fun compactCoverScaleHonorsNativeTextSizeAndAvoidsLandscape() {
        val p = WindowPlan(Layout.Compact)
        assertEquals(1f, p.contentScale(360f, 800f), 0f)
        assertTrue(p.contentScale(443f, 994f) in 1.08f..1.11f)
        assertEquals(1f, p.contentScale(842f, 396f), 0f)
        assertEquals(1f, WindowPlan(Layout.Expanded).contentScale(828f, 920f), 0f)
    }

    @Test fun settingsIsCenteredWithNavigationAndControlsClearOfTheActualCrease() {
        for (hinge in listOf(Hinge(true, 383f, 397f), Hinge(true, 445f, 445f, false),
                Hinge(false, 352f, 374f))) {
            val width = 866f
            val height = 848f
            val plan = WindowPlan.measure(width, height, false, hinge)
            val frame = plan.settingsFrame(width, height, 12f, 44f)
            val outer = if (hinge.vertical) (width - frame.width) / 2 else height - frame.height + WindowPlan.SETTINGS_HANDLE
            val edgeSpace = if (hinge.vertical) 4f else 10f
            assertEquals(hinge.start - edgeSpace, outer + frame.index, .01f)
            assertEquals(hinge.end + edgeSpace, outer + frame.index + frame.gutter, .01f)
            if (hinge.vertical) assertEquals(hinge.end - hinge.start + 26f, frame.gutter + 18f, .01f)
            assertEquals(!hinge.vertical, frame.stacked)
            if (!hinge.separates) assertEquals(Layout.Expanded, plan.layout)
            assertEquals(frame, WindowPlan.measure(width, height, true, hinge, 290f).settingsFrame(width, height, 12f, 44f))
        }
    }

    @Test fun flatSettingsWithoutAHingeUsesABoundedWideDialog() {
        val frame = WindowPlan(Layout.Expanded).settingsFrame(1570f, 1010f)
        assertEquals(640f, frame.width, 0f)
        assertEquals(757.5f, frame.height, 0f)
        assertEquals(256f, frame.index, 0f)
        assertEquals(1f, frame.gutter, 0f)
        assertFalse(frame.stacked)
    }

    @Test fun wideSetupKeepsBothPanesClearOfTheActualFold() {
        for (fold in listOf(Hinge(true, 370f, 398f), Hinge(true, 448f, 448f, false), Hinge(false, 410f, 424f))) {
            val plan = WindowPlan.measure(850f, 898f, true, fold)
            val frame = plan.setupFrame(850f, 898f)!!
            assertEquals(!fold.vertical, frame.stacked)
            assertEquals(fold.start - 8f, frame.steps, .01f)
            assertEquals(fold.end + 8f, frame.steps + frame.gutter, .01f)
        }
    }

    @Test fun setupStaysSinglePaneOnPhonesAndConstrainsTheStepsOnTablets() {
        assertNull(WindowPlan(Layout.Compact).setupFrame(430f, 870f))
        assertEquals(340f, WindowPlan(Layout.Expanded).setupFrame(885f, 834f)!!.steps, .01f)
        assertEquals(420f, WindowPlan(Layout.Expanded).setupFrame(1700f, 834f)!!.steps, .01f)
    }

    @Test fun draggingEitherEdgeChangesTheTabListInTheExpectedDirection() {
        val width = 880f
        val left = WindowPlan.measure(width, 910f, false, null, 315f)
        val right = WindowPlan.measure(width, 910f, true, null, 315f)
        assertEquals(356f, left.resizeBy(width, 315f, 41f), .01f)
        assertEquals(274f, right.resizeBy(width, 315f, 41f), .01f)
        assertEquals(464f, left.resizeBy(width, 315f, 1000f), .01f)
        assertEquals(264f, right.resizeBy(width, 315f, 1000f), .01f)
        assertEquals(315f, left.resizeBy(width, 315f, Float.NaN), .01f)
    }

    @Test fun bookResizeDoesNotMoveTheWebPageOrAffectFlatWidth() {
        val hinge = Hinge(true, 406f, 418f)
        for (right in listOf(false, true)) {
            val original = WindowPlan.measure(865f, 905f, right, hinge, 365f)
            val resized = WindowPlan.measure(865f, 905f, right, hinge, 365f, 316f)
            assertEquals(316f, resized.tabListWidth, .01f)
            assertEquals(original.sidebar, resized.sidebar, .01f)
            assertEquals(original.widthForModal(865f, false), resized.widthForModal(865f, false), .01f)
            assertEquals(original.sidebar, resized.resizeBy(865f, 316f, if (right) -500f else 500f), .01f)
            assertEquals(365f, WindowPlan.measure(865f, 905f, right, null, 365f, 316f).tabListWidth, .01f)
        }
    }

    @Test fun wideSettingsHasASingleCompactHeaderAndFullTouchTargets() {
        assertEquals(64f, WindowPlan.SETTINGS_HANDLE + WindowPlan.SETTINGS_TITLE, .01f)
        assertTrue(WindowPlan.SETTINGS_TITLE >= 48f)
    }

    @Test fun outdatedHingeIsIgnoredDuringConfigurationChange() {
        assertEquals(Layout.Compact, WindowPlan.measure(364f, 752f, false, Hinge(true, 422f, 422f)).layout)
        assertEquals(Layout.Expanded, WindowPlan.measure(851f, 884f, false, Hinge(false, 0f, 0f)).layout)
    }
}
