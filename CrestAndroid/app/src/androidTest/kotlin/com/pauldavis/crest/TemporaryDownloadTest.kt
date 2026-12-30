// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import android.app.Application
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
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
import com.pauldavis.crest.model.AppLinks
import com.pauldavis.crest.model.Placement
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.newId
import com.pauldavis.crest.ui.BrowserOverlays
import com.pauldavis.crest.ui.BrowserTheme
import com.pauldavis.crest.ui.WebContent
import com.pauldavis.crest.web.LocalPages
import com.pauldavis.crest.web.AppLink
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

    @Test fun slackRedirectRequiresConfirmationAndKeepsQuickWindow() = withPool { model, pool ->
        val peek = Overlay.Peek("about:blank", external = true)
        compose.runOnIdle { model.overlay = peek }
        val page = compose.runOnIdle { checkNotNull(pool.get(peek.tab.id)) }
        val runner = InstrumentationRegistry.getInstrumentation()
        val launches = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                launches.add(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        runner.addMonitor(monitor)
        try {
            compose.runOnIdle {
                page.view.loadDataWithBaseURL("https://slack.com/", "<title>Continue</title>",
                    "text/html", "utf-8", null)
            }
            compose.waitUntil(8000) { page.title == "Continue" }
            val direct = "slack://channel?team=T123&id=C123"
            val wrapped = "intent://channel?team=T123&id=C123#Intent;scheme=slack;package=com.Slack;" +
                "S.browser_fallback_url=https%3A%2F%2Fexample.org;S.untrusted=data;launchFlags=0x10000000;end"
            for (url in listOf(direct, wrapped)) {
                compose.runOnIdle { page.view.evaluateJavascript("location.href='$url'", null) }
                compose.waitUntil(5000) { (model.overlay as? Overlay.Peek)?.prompt is Overlay.OpenApp }
                compose.runOnIdle { assertTrue(launches.isEmpty()) }
                compose.onNodeWithText(if (url == direct) "Cancel" else "Open Slack").performClick()
                compose.runOnIdle {
                    assertEquals(peek, model.overlay)
                    assertSame(page, pool.get(peek.tab.id))
                    assertEquals("Continue", page.view.title)
                }
            }
            val intent = launches.single()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(setOf(Intent.CATEGORY_BROWSABLE), intent.categories)
            assertEquals("com.Slack", intent.`package`)
            assertEquals(direct, intent.dataString)
            assertNull(intent.component)
            assertNull(intent.selector)
            assertNull(intent.extras)
            assertEquals(0, intent.flags)
        } finally {
            runner.removeMonitor(monitor)
        }
    }

    @Test fun handoffRejectsInternalSchemesAndConflictingTargets() {
        for (url in listOf("file:///local", "data:text/html,content", "javascript:alert(1)", "about:blank",
            "android-app://other/https/example.com", "intent://file#Intent;scheme=FiLe;end",
            "intent://test#Intent;scheme=example;SEL;action=android.intent.action.SEND;end",
            "intent://test#Intent;scheme=example;package=com.other;component=com.other/.Other;end", "slack://user@host", "intent://test#Intent;scheme=slack;package=com.other;end",
            "intent://example.org#Intent;scheme=content;package=com.Slack;end",
            "intent://slack.com.example.org#Intent;scheme=https;package=com.Slack;end",
            "intent://test#Intent;scheme=slack;component=com.Slack/.Other;end",
            "intent://test#Intent;scheme=slack;action=android.intent.action.SEND;end")) {
            assertNull(url, AppLink.from(Uri.parse(url)))
        }
        assertNotNull(AppLink.from(Uri.parse("intent://app.slack.com/client#Intent;scheme=https;package=com.Slack;end")))
    }

    @Test fun appLinksUseBrowsableViewsOrComposeActionsAndSafeFallbacks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((url, action) in listOf("tel:+15555550100" to Intent.ACTION_DIAL,
            "sms:123?body=Hello" to Intent.ACTION_SENDTO, "mailto:test@example.com" to Intent.ACTION_SENDTO,
            "geo:1,2" to Intent.ACTION_VIEW, "spotify:track:example" to Intent.ACTION_VIEW,
            "discord://channels/123/456" to Intent.ACTION_VIEW, "reddit://r/example" to Intent.ACTION_VIEW,
            "vnd.youtube:example" to Intent.ACTION_VIEW)) {
            val link = checkNotNull(AppLink.from(Uri.parse(url))?.resolve(context))
            val intent = checkNotNull(link.intent(true))
            assertEquals(url, intent.dataString)
            assertEquals(action, intent.action)
            if (action == Intent.ACTION_VIEW) assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertNull(intent.component)
            assertNull(intent.extras)
            assertEquals(0, intent.flags)
        }
        val raw = "intent://open#Intent;scheme=example;package=com.example.app;S.browser_fallback_url="
        val link = checkNotNull(AppLink.from(Uri.parse(raw + "https%3A%2F%2Fexample.org%2F;end")))
        assertEquals("https://example.org/", link.fallback)
        assertEquals("com.example.app", link.intent(true)?.`package`)
        assertNull(AppLink.from(Uri.parse(raw + "javascript%3Aalert(1);end"))?.fallback)
        assertNull(AppLink.from(Uri.parse("https://no-app.invalid/"))?.resolve(context))
        assertNull(AppLink.from(Uri.parse("intent://open#Intent;scheme=example;package=${context.packageName};end"))
            ?.resolve(context))
    }

    @Test fun missingAppAndNeverKeepFallbackInTheSameWindow() = withPool { model, pool ->
        val peek = Overlay.Peek("about:blank", external = true)
        compose.runOnIdle { model.overlay = peek }
        val page = compose.runOnIdle { checkNotNull(pool.get(peek.tab.id)) }
        for (choice in listOf(AppLinks.Ask, AppLinks.Never)) {
            val fallback = "http://127.0.0.1:1/${choice.name}"
            val url = "intent://open#Intent;scheme=crestmissing;package=com.example.crestmissing;" +
                "S.browser_fallback_url=${Uri.encode(fallback)};end"
            compose.runOnIdle {
                model.preferences { it.copy(appLinks = choice) }
                page.view.loadDataWithBaseURL("https://test.example/", "<title>${choice.name}</title>",
                    "text/html", "utf-8", null)
            }
            compose.waitUntil(8000) { page.title == choice.name }
            compose.runOnIdle { page.view.evaluateJavascript("location.href='$url'", null) }
            if (choice == AppLinks.Ask) {
                compose.waitUntil(5000) { (model.overlay as? Overlay.Peek)?.prompt is Overlay.OpenApp }
                compose.onNodeWithText("Open app").performClick()
            }
            compose.waitUntil(8000) { page.error?.address == fallback }
            compose.runOnIdle {
                assertSame(page, pool.get(peek.tab.id))
                assertEquals(peek, model.overlay)
            }
        }
    }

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

    @Test fun sharedPinKeepsItsLivePageAndUpdatesThePrimary() = withPool { model, pool ->
        compose.runOnIdle {
            val primary = model.space.id
            val pin = Tab.web("https://127.0.0.1:1/").copy(placement = Placement.Pinned)
            model.addTab(pin)
            val page = pool.acquire(model.space, pin, false)
            model.update { it.addSpace(primary) }
            val child = model.space.id
            model.select(pin.id)
            assertSame(page, pool.acquire(model.space, requireNotNull(model.tab), false))
            assertEquals(child, page.spaceId)
            model.loaded(page.spaceId, pin.id, "https://example.org/", "New page", false)
            assertEquals("New page", model.profile.tab(pin.id)?.title)
            model.select(pin.id, primary)
            assertSame(page, pool.acquire(model.space, requireNotNull(model.tab), false))
            assertEquals(primary, page.spaceId)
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
