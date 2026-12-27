// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import android.app.Application
import android.app.DownloadManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pauldavis.crest.model.newId
import com.pauldavis.crest.ui.BrowserOverlays
import com.pauldavis.crest.ui.BrowserTheme
import com.pauldavis.crest.ui.WebContent
import com.pauldavis.crest.web.LocalPages
import com.pauldavis.crest.web.WebPool
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemporaryDownloadTest {
    @get:Rule val compose = createComposeRule()

    @Test fun externalWindowSurvivesCancelAndDownload() = exercise(external = true)
    @Test fun peekSurvivesLinkMenuAndDownload() = exercise(external = false)

    @Test fun popupTransportOwnsOnlyItsQuickWindow() = withPool(showOpener = true) { model, pool ->
        val opener = compose.runOnIdle { checkNotNull(pool.current).view }
        compose.waitUntil(5000) { compose.runOnUiThread { opener.hasWindowFocus() } }
        val transport = opener.WebViewTransport()
        val popup = compose.runOnIdle {
            val handler = Handler(Looper.getMainLooper())
            val chrome = checkNotNull(opener.webChromeClient)
            assertFalse(chrome.onCreateWindow(opener, false, false, handler.obtainMessage(0, transport)))
            assertNull(model.overlay)
            assertTrue(chrome.onCreateWindow(opener, false, true, handler.obtainMessage(0, transport)))
            val id = (model.overlay as Overlay.Peek).tab.id
            assertTrue(model.space.tabs.none { it.id == id })
            checkNotNull(pool.get(id))
        }
        compose.onNodeWithText("Keep Tab").assertIsNotEnabled()
        compose.runOnIdle {
            assertSame(transport.webView, popup.view)
            assertTrue(popup.view.isShown)
            assertEquals(pool.current?.profile, popup.profile)
            checkNotNull(opener.webChromeClient).onCloseWindow(opener)
            assertEquals(popup.tabId, (model.overlay as Overlay.Peek).tab.id)
            checkNotNull(popup.view.webChromeClient).onCloseWindow(popup.view)
        }
        compose.runOnIdle {
            assertNull(model.overlay)
            assertTrue(popup.destroyed)
            assertNull(pool.get(popup.tabId))
            assertSame(opener, pool.current?.view)
            assertTrue(model.space.archive.isEmpty())
        }
    }

    private fun withPool(showOpener: Boolean = false, body: (BrowserModel, WebPool) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "peek-${newId()}").apply { mkdirs() }
        val app = object : Application() {
            init { attachBaseContext(context) }
            override fun getFilesDir() = directory
        }
        val model = compose.runOnIdle { BrowserModel(app) }
        compose.waitUntil(5000) { model.ready }
        lateinit var pool: WebPool
        compose.runOnIdle { model.setup = false }
        compose.setContent {
            val owner = checkNotNull(LocalActivity.current)
            pool = remember { WebPool(owner, model, {}) { _, _ -> false } }
            BrowserTheme(model) {
                CompositionLocalProvider(LocalPages provides pool) {
                    if (showOpener) WebContent(checkNotNull(model.tab), Modifier.fillMaxSize())
                    model.overlay?.let { BrowserOverlays(it) }
                }
            }
        }
        try {
            body(model, pool)
        } finally {
            compose.runOnIdle {
                model.overlay = null
                val manager = context.getSystemService(DownloadManager::class.java)
                model.profile.downloads.forEach { manager.remove(it.number) }
                pool.destroy()
            }
            directory.deleteRecursively()
        }
    }

    private fun exercise(external: Boolean) = withPool { model, pool ->
        val peek = Overlay.Peek("about:blank", external)
        val id = peek.tab.id
        compose.runOnIdle { model.overlay = peek }
        val page = compose.runOnIdle { checkNotNull(pool.get(id)) }
        // Use only local HTML. The manager request targets an unused loopback
        // port and is removed immediately after enqueue, without fetching an APK.
        val filename = "test-${newId()}.apk"
        val url = "http://127.0.0.1:1/$filename"
        compose.runOnIdle {
            page.view.loadDataWithBaseURL("https://test.example/", "<title>Original</title><p>Still here</p>",
                "text/html", "utf-8", null)
        }
        compose.waitUntil(8000) { page.title == "Original" }
        fun checkWindow() {
            compose.runOnIdle {
                assertSame(peek.tab, (model.overlay as Overlay.Peek).tab)
                assertSame(page, pool.get(id))
                assertFalse(page.destroyed)
                assertEquals("Original", page.view.title)
                assertTrue(model.space.tabs.none { it.id == id })
            }
        }
        repeat(2) { attempt ->
            compose.runOnIdle {
                if (external) model.showPagePrompt(Overlay.DownloadRequest(url, filename, null), id)
                else model.showPagePrompt(Overlay.Link(url), id)
            }
            if (!external) compose.onNodeWithText("Download Linked File").performClick()
            compose.onNodeWithText("Check this file before downloading").assertIsDisplayed()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                compose.onNodeWithText("Downloads").assertIsSelected()
                if (!external || attempt == 0) compose.onNodeWithText("Crest only").performClick().assertIsSelected()
            }
            checkWindow()
            compose.onNodeWithText(if (attempt == 0) "Cancel" else "Download").performClick()
            compose.onNodeWithText("Keep Tab").assertIsDisplayed()
            checkWindow()
            compose.runOnIdle {
                assertEquals(peek, model.overlay)
                assertEquals(attempt, model.profile.downloads.size)
            }
        }
        compose.onNodeWithContentDescription("Close").performClick()
        compose.runOnIdle {
            assertNull(model.overlay)
            assertTrue(page.destroyed)
            assertNull(pool.get(id))
        }
    }
}
