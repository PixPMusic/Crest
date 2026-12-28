// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.AppLinks
import com.pauldavis.crest.model.Preferences
import com.pauldavis.crest.ui.downloadName
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class TemporaryPromptTest {
    private val page = "https://example.org/"
    private val download = Overlay.DownloadRequest(page + "sample.apk", "sample.apk", null)

    @Test fun appLinksAskOnUpgradeAndNeverAutoLaunchFromPrivatePagesOrRedirects() {
        val gson = Gson()
        assertEquals(AppLinks.Ask, gson.fromJson("{}", Preferences::class.java).appLinks)
        for (choice in AppLinks.entries) {
            val restored = gson.fromJson(gson.toJson(Preferences(appLinks = choice)), Preferences::class.java)
            assertEquals(choice, restored.appLinks.decision(privateMode = false, gesture = true))
            val guarded = if (choice == AppLinks.Never) AppLinks.Never else AppLinks.Ask
            assertEquals(guarded, choice.decision(privateMode = true, gesture = true))
            assertEquals(guarded, choice.decision(privateMode = false, gesture = false))
        }
    }

    @Test fun downloadsUseVisibleSafeNamesAndPreserveTheExtension() {
        assertEquals("sample.apk", downloadName("../../.sample.apk "))
        assertEquals("sample-abc.apk", downloadName("sample.apk", "abc"))
        assertEquals("README-abc", downloadName("README", "abc"))
        assertEquals("download", downloadName(".."))
        val long = downloadName("界".repeat(150) + ".apk")
        assertTrue(long.endsWith(".apk"))
        assertTrue(long.toByteArray().size <= 210)
    }

    @Test fun downloadLeavesTheQuickWindowAndItsTabIntact() {
        val window = Overlay.Peek(page, external = true)
        val prompted = window.withPagePrompt(download, window.tab.id, "background") as Overlay.Peek
        assertSame(window.tab, prompted.tab)
        assertSame(download, prompted.prompt)
        val returned = prompted.dismissed() as Overlay.Peek
        assertEquals(window, returned)
        assertSame(window.tab, returned.tab)
        assertNull(returned.dismissed())
    }

    @Test fun longPressDownloadReplacesOnlyTheLinkMenu() {
        val peek = Overlay.Peek(page)
        val menu = peek.withPagePrompt(Overlay.Link(download.url), peek.tab.id, null)
        val prompted = menu.withPagePrompt(download, null, null) as Overlay.Peek
        assertSame(download, prompted.prompt)
        assertEquals(peek, prompted.dismissed())
    }

    @Test fun staleCallbacksCannotCoverAnotherWindowOrReplaceAPendingDecision() {
        val peek = Overlay.Peek(page)
        val other = Overlay.Peek(page)
        assertSame(peek, peek.withPagePrompt(download, "background", "background"))
        assertSame(other, other.withPagePrompt(download, peek.tab.id, null))
        assertNull(null.withPagePrompt(download, peek.tab.id, "background"))
        val prompted = peek.withPagePrompt(download, peek.tab.id, null)
        assertSame(prompted, prompted.withPagePrompt(Overlay.Link(page), peek.tab.id, null))
    }

    @Test fun aNormalTabStillGetsAStandalonePrompt() {
        val prompt = null.withPagePrompt(download, "current", "current")
        assertSame(download, prompt)
        assertNull(prompt.dismissed())
    }
}
