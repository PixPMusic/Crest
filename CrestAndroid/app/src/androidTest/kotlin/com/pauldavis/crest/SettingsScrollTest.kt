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
import com.pauldavis.crest.ui.SettingsContent
import com.pauldavis.crest.model.Kind
import com.pauldavis.crest.model.Tab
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

    @Test fun foldKeepsSectionAndReturnsToPreviousTab() {
        val model = testModel()
        compose.waitUntil(10_000) { model.ready }
        compose.runOnIdle {
            val page = Tab.web("https://example.com")
            model.addTab(page)
            model.addTab(Tab.web("https://example.org").copy(lastUsed = Long.MAX_VALUE), focus = false)
            model.overlay = Overlay.Settings(Panel.Appearance)
            model.adaptSettings(true)
            val settings = requireNotNull(model.visibleTab)
            assertEquals(Kind.Settings, settings.kind)
            assertEquals(null, model.overlay)
            model.select(page.id)
            model.overlay = Overlay.Settings()
            model.adaptSettings(true)
            assertEquals(settings.id, model.visibleTab?.id)
            assertEquals(listOf(Panel.Appearance), model.settingsFor(settings.id).path)
            model.overlay = Overlay.Settings(Panel.Privacy)
            model.adaptSettings(true)
            assertEquals(1, model.space.tabs.count { it.kind == Kind.Settings })
            model.adaptSettings(false)
            assertEquals(page.id, model.visibleTab?.id)
            assertEquals(listOf(Panel.Privacy), (model.overlay as Overlay.Settings).path)
            assertEquals(0, model.space.tabs.count { it.kind == Kind.Settings })
            model.adaptSettings(true)
            val reopened = requireNotNull(model.visibleTab)
            assertEquals(listOf(Panel.Privacy), model.settingsFor(reopened.id).path)
            model.close(reopened.id)
            assertEquals(page.id, model.visibleTab?.id)
            assertEquals(0, model.space.archive.size)
        }
    }

    private fun testModel(): BrowserModel {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "settings-scroll-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val app = object : Application() {
            init { attachBaseContext(context) }
            override fun getFilesDir() = directory
        }
        return compose.runOnIdle { BrowserModel(app) }
    }

    private fun checkScroll(layout: Layout) {
        val model = testModel()
        val navigation = Overlay.Settings()
        compose.setContent {
            BrowserTheme(model) {
                CompositionLocalProvider(LocalWindowPlan provides WindowPlan(layout)) {
                    SettingsContent(navigation, if (layout == Layout.Expanded) "settings" else null)
                }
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
