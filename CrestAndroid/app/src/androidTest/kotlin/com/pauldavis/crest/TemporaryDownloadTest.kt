// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import android.app.Application
import android.app.DownloadManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pauldavis.crest.model.newId
import com.pauldavis.crest.ui.BrowserOverlays
import com.pauldavis.crest.ui.BrowserTheme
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

    private fun exercise(external: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "peek-${newId()}").apply { mkdirs() }
        val app = object : Application() {
            init { attachBaseContext(context) }
            override fun getFilesDir() = directory
        }
        val model = compose.runOnIdle { BrowserModel(app) }
        compose.waitUntil(5000) { model.ready }
        val peek = Overlay.Peek("about:blank", external)
        val id = peek.tab.id
        lateinit var pool: WebPool
        compose.runOnIdle { model.overlay = peek }
        compose.setContent {
            val owner = checkNotNull(LocalActivity.current)
            pool = remember { WebPool(owner, model, {}) { _, _ -> false } }
            BrowserTheme(model) {
                CompositionLocalProvider(LocalPages provides pool) {
                    model.overlay?.let { BrowserOverlays(it) }
                }
            }
        }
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
        try {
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
        } finally {
            compose.runOnIdle {
                val manager = context.getSystemService(DownloadManager::class.java)
                model.profile.downloads.forEach { manager.remove(it.number) }
                pool.destroy()
            }
            directory.deleteRecursively()
        }
    }
}
