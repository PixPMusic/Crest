// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import com.pauldavis.crest.web.Completions
import com.pauldavis.crest.web.Filter
import org.junit.Assert.*
import org.junit.Test

class FeaturesTest {
    @Test fun localCalculatorHonorsPrecedenceAndRejectsPartialExpressions() {
        assertEquals("42", Calculator.result("6 × (3 + 4)"))
        assertEquals("-7", Calculator.result("-1 - 3 * 2"))
        assertEquals("0.3", Calculator.result("0.1 + 0.2"))
        assertEquals("12", Calculator.result("24 ÷ 2"))
        listOf("6/0", "6 * (4", "4 + cats", "2", "37.2.6*1", "4+5)", "url.example", "1+".repeat(100)).forEach {
            assertNull(it, Calculator.result(it))
        }
    }

    @Test fun searchProviderShortcutsAndCustomTemplates() {
        val provider = SiteSearch("lib", "Library", "https://library.example/find?q=%s")
        val s = Session(settings = Preferences(engines = listOf(provider)))
        assertTrue(provider.valid())
        assertFalse(provider.copy(template = "https://%s.example/").valid())
        assertFalse(provider.copy(template = "http://test.example/q=%s").valid())
        assertFalse(provider.copy(shortcut = "a b").valid())
        assertEquals("https://library.example/find?q=red+%26+blue", s.resolve("lib red & blue"))
        assertEquals("https://www.youtube.com/results?search_query=lofi", s.resolve("\$yt lofi"))
        assertEquals("https://www.google.com/search?q=yt+lofi", s.resolve("yt lofi"))
        assertEquals("https://www.youtube.com/results?search_query=example.com",
            s.copy(settings = s.settings.copy(shortcutMode = providerTriggers[1])).resolve("yt example.com"))
        assertEquals("yt", s.settings.provider("YouTube", viaTab = true)?.shortcut)
        assertNull(s.settings.copy(shortcutMode = "Never").provider("\$yt lofi"))
    }

    @Test fun remoteSuggestionsAreOptInAndNeverIncludePrivateOrUrlText() {
        val p = Preferences()
        val space = Space()
        assertFalse(Completions.eligible(space, p, "flowers"))
        val optIn = p.copy(showSuggestions = true)
        assertTrue(Completions.eligible(space, optIn, "flowers"))
        assertFalse(Completions.eligible(Session.privateSession(optIn).active, optIn, "flowers"))
        assertFalse(Completions.eligible(space.copy(suggestions = false), optIn, "flowers"))
        listOf("https://example.com", "example.com", "abc@example", "2+2", "a", "\$yt cars", "local/path").forEach {
            assertFalse(it, Completions.eligible(space, optIn, it))
        }
        assertEquals(listOf("red sky", "red sea"), Completions.parse("""["red",["red","red sky",2, "red sea", "red sky"]]""", "red"))
        assertTrue(Completions.parse("invalid", "red").isEmpty())
    }

    @Test fun requestFilterUsesHostBoundariesAndSelectedRules() {
        val basic = Filter(true)
        assertTrue(basic.blocks("example.com", "cdn.doubleclick.net"))
        assertFalse(basic.blocks("example.com", "notdoubleclick.net"))
        assertFalse(basic.blocks("example.com", "google-analytics.com"))
        assertTrue(basic.copy(strict = true).blocks("example.com", "google-analytics.com"))
        assertFalse(basic.copy(disabledSites = setOf("example.com")).blocks("example.com", "doubleclick.net"))
        assertFalse(basic.blocks("doubleclick.net", "doubleclick.net"))
        assertTrue(basic.copy(blockedHosts = setOf("ads.example")).blocks("example.com", "a.ads.example"))
    }

    @Test fun routeUsesMostSpecificDomainAndIsRemovedWithItsSpace() {
        val s = Session().addSpace()
        val rules = listOf(Route("example.com", s.spaces.first().id), Route("work.example.com", s.active.id))
        val p = Preferences(routes = rules, startupSpace = s.active.id)
        assertEquals(s.active.id, p.route("sub.work.example.com")?.spaceId)
        assertNull(p.route("notexample.com"))
        assertEquals("example.com", Address.routeHost("https://Example.com/query"))
        val next = s.copy(settings = p).deleteSpace(s.active.id)
        assertEquals(listOf(rules.first()), next.settings.routes)
        assertNull(next.settings.startupSpace)
    }

    @Test fun tidyIsStableAndOnlyGroupsRepeatedOpenHosts() {
        val tabs = List(5) { Tab.web("https://example.com/$it") } + Tab.web("https://sample.example")
        val original = Space(tabs = tabs).place(tabs[2].id, Placement.Saved).split(tabs[3].id, tabs[4].id)
        val tidy = original.tidy()
        assertEquals("example.com", tidy.folders.single().name)
        assertEquals(listOf(tabs[0].id, tabs[1].id), tidy.tabs.filter { it.folderId != null }.map { it.id })
        assertEquals(tidy, tidy.tidy())
        assertEquals(original.selectedId, tidy.selectedId)
        assertEquals(original, tidy.ungroup(tidy.folders.single().id))
    }

    @Test fun retentionIsIndependentAcrossRecordTypes() {
        val t = 5L * 86_400_000
        val old = t - 86_400_001
        val url = "https://example.com"
        val tab = Tab.web(url)
        val s = Space(historyDays = 1, archiveDays = 7, downloadsDays = 0,
            archive = listOf(Archived(tab, old)), downloads = listOf(Download(1, url, "example.pdf", old)))
            .visited(url, "old", old).visited("$url/2", "new", t)
        val next = s.retain(t)
        assertEquals("new", next.history.single().title)
        assertEquals(s.archive, next.archive)
        assertEquals(s.downloads, next.downloads)
        assertEquals(2, next.visited("$url/2", "second", t + 1).history.single().count)
        assertTrue(s.copy(archiveDays = 1, downloadsDays = 1).retain(t).run { downloads.isEmpty() && archive.isEmpty() })
    }
}
