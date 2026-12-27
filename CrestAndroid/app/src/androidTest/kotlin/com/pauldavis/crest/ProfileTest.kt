// SPDX-License-Identifier: MPL-2.0
@file:Suppress("RequiresFeature")

package com.pauldavis.crest

import android.webkit.WebView
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pauldavis.crest.model.*
import com.pauldavis.crest.web.WebProfiles
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real provider, fresh synthetic identities, no page loads, existing Spaces are untouched. */
@RunWith(AndroidJUnit4::class)
class ProfileTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val origin = "https://crest-test.example/"
    private val stored = "sample=blue"
    private fun main(action: () -> Unit) = runner.runOnMainSync { action() }

    @Test fun subSpacesShareOnlyTheirParentAndPrivateDataIsDiscarded() {
        assumeTrue(WebProfiles.supported)
        val first = Space()
        val child = Space(parentId = first.id)
        val second = Space()
        val isolated = Session.privateSession(Preferences()).active
        val keys = listOf(first, child, second, isolated).map(WebProfiles::name)
        assertEquals(keys.first(), keys[1])
        assertEquals(3, keys.distinct().size)
        val views = mutableListOf<WebView>()
        val finished = CountDownLatch(1)
        try {
            main {
                for (space in listOf(first, child, second, isolated)) {
                    val view = WebView(runner.targetContext)
                    views.add(view)
                    WebProfiles.attach(view, space)
                    assertEquals(WebProfiles.name(space), WebViewCompat.getProfile(view).name)
                }
                fun cookies(i: Int) = WebViewCompat.getProfile(views[i]).cookieManager
                cookies(0).setCookie(origin, stored)
                assertEquals(stored, cookies(1).getCookie(origin))
                assertNull(cookies(2).getCookie(origin))
                assertNull(cookies(3).getCookie(origin))
                cookies(3).setCookie(origin, "sample=violet")
                assertEquals("sample=violet", cookies(3).getCookie(origin))
                assertEquals(stored, cookies(0).getCookie(origin))
                views.removeAt(3).destroy()
                WebProfiles.discard(keys[3]) { finished.countDown() }
            }
            assertTrue("Profile cleanup callback", finished.await(15, TimeUnit.SECONDS))
            main {
                val provider = ProfileStore.getInstance()
                assertNull(provider.getProfile(keys[3])?.cookieManager?.getCookie(origin))
                assertEquals(stored, provider.getProfile(keys[0])!!.cookieManager.getCookie(origin))
            }
        } finally {
            main {
                views.forEach { it.destroy() }
                keys.distinct().forEach { WebProfiles.discard(it) }
            }
        }
    }

    @Test fun removingOneSiteDoesNotRemoveUnrelatedCookies() {
        assumeTrue(WebProfiles.supported && WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA))
        val name = WebProfiles.name(Space())
        val other = "https://elsewhere.test/"
        val finished = CountDownLatch(1)
        try {
            main {
                val cookies = ProfileStore.getInstance().getOrCreateProfile(name).cookieManager
                cookies.setCookie(origin, stored)
                cookies.setCookie(other, "sample=green")
                assertEquals(stored, cookies.getCookie(origin))
                assertTrue(WebProfiles.clear(name, Address.host(origin)) { finished.countDown() })
            }
            assertTrue("Site cleanup callback", finished.await(15, TimeUnit.SECONDS))
            main {
                val cookies = ProfileStore.getInstance().getProfile(name)!!.cookieManager
                assertNull(cookies.getCookie(origin))
                assertEquals("sample=green", cookies.getCookie(other))
            }
        } finally {
            main { WebProfiles.discard(name) }
        }
    }

    @Test fun privateEditorsRetainActionsWhileRequestingNoPersonalizedLearning() {
        main {
            val info = EditorInfo()
            info.imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            info.requestPrivateInput()
            assertEquals(EditorInfo.IME_ACTION_GO, info.imeOptions and EditorInfo.IME_MASK_ACTION)
            assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI)
            assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            val view = PrivateWebView(runner.targetContext)
            try {
                val webInfo = EditorInfo()
                view.onCreateInputConnection(webInfo)
                assertNotEquals(0, webInfo.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
                assertFalse(view.isSaveEnabled || view.isSaveFromParentEnabled)
                assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, view.importantForAutofill)
            } finally { view.destroy() }
        }
    }

    @Test fun realAppStorageRoundTripKeepsPrivateChangesOutOfTheFile() {
        val file = File(runner.targetContext.cacheDir, "test-" + newId() + ".json")
        try {
            val tab = Tab.web(origin)
            val store = CoreWorkspaceStore(file)
            val sample = Session(spaces = listOf(Space(tabs = listOf(tab))))
            store.save(sample)
            assertEquals(sample, CoreWorkspaceStore(file).read())
            val other = Session.privateSession(sample.settings)
            assertTrue(runCatching { store.save(other) }.isFailure)
            assertEquals(sample, CoreWorkspaceStore(file).read())
        } finally {
            file.delete()
        }
    }
}
