// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pauldavis.crest.model.Layout
import com.pauldavis.crest.model.WindowPlan
import com.pauldavis.crest.ui.BrowserTheme
import com.pauldavis.crest.ui.LocalWindowPlan
import com.pauldavis.crest.ui.SettingsSheet
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScrollTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactSettingsKeepSearchAndHeaderInPlace() = checkScroll(Layout.Compact)
    @Test fun expandedSettingsKeepSearchAndHeaderInPlace() = checkScroll(Layout.Expanded)

    private fun checkScroll(layout: Layout) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = object : Application() {
            init { attachBaseContext(context) }
            override fun getFilesDir() = File(context.cacheDir, "settings-scroll-test")
        }
        val model = compose.runOnIdle { BrowserModel(app) }
        compose.setContent {
            BrowserTheme(model) {
                CompositionLocalProvider(LocalWindowPlan provides WindowPlan(layout)) { SettingsSheet(null) }
            }
        }
        compose.waitForIdle()
        val list = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Ad Blocking")))
        val header = compose.onNodeWithText("Done")
        val search = compose.onNodeWithText("Search settings", useUnmergedTree = true)
        val top = header.fetchSemanticsNode().boundsInWindow.top
        val pinned = search.fetchSemanticsNode().boundsInWindow.top
        repeat(2) {
            list.performTouchInput { swipeUp(durationMillis = 130) }
            compose.waitForIdle()
            compose.onNodeWithText("About").assertIsDisplayed()
            assertEquals(top, header.fetchSemanticsNode().boundsInWindow.top, 1f)
            assertEquals(pinned, search.fetchSemanticsNode().boundsInWindow.top, 1f)
            list.performTouchInput { swipeDown(durationMillis = 130) }
            compose.waitForIdle()
            compose.onNode(hasText("General") and hasClickAction()).assertIsDisplayed()
            assertEquals(top, header.fetchSemanticsNode().boundsInWindow.top, 1f)
        }
    }
}
