// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun normalDataRoundTripsWithStableIdentityAndNoPartialFile() {
        val store = SessionStore(File(temp.root, "session.json"))
        val folder = Folder(name = "Ideas")
        val example = Tab.web("https://example.com")
        val space = Space(folders = listOf(folder)).add(example).place(example.id, Placement.Saved, folder.id)
        val controls = BarPreset.RightHand.controls.atEnd(BarPiece.Back, true).insert(BarPiece.Share, 1)
        val settings = Preferences(addressTop = true, compactBar = controls, windowPreset = WindowPreset.BottomBar)
        val original = Session(spaces = listOf(space), settings = settings).addSpace(space.id)
        store.write(original)
        assertEquals(original, store.read())
        assertEquals(space.id, store.read().active.profileId)
        assertEquals(1, temp.root.listFiles()!!.size)
        listOf(folder.id, space.id, example.id).forEach { assertEquals(it, UUID.fromString(it).toString()) }
    }

    @Test fun compactBarRepairsDuplicateAndMissingPiecesAndProtectsTheAddress() {
        val damaged = BarControls(listOf(BarPiece.Tabs, BarPiece.Tabs), BarPiece.Tabs, BarPiece.Address)
        val fixed = damaged.settled()
        assertEquals(listOf(BarPiece.Address, BarPiece.Tabs), fixed.pieces)
        assertEquals(fixed, fixed.without(BarPiece.Address).atEnd(BarPiece.Address, leading = false))
        val swapped = BarPreset.Crest.controls.atEnd(BarPiece.Back, leading = false)
        assertEquals(BarPiece.Back, swapped.trail)
        assertEquals(BarPiece.Reload, swapped.row.first())
        assertEquals(swapped, swapped.settled())
    }

    @Test fun privateSessionsNeverReachDiskOrExchange() {
        val safe = Session()
        val file = File(temp.root, "state")
        val store = SessionStore(file)
        store.write(safe)
        val other = Session.privateSession(safe.settings)
        val page = Tab.web("https://private.example/")
        val p = other.active.add(page).visited(page.url, page.title).remove(setOf(page.id))
        assertTrue(p.history.isEmpty() && p.archive.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { store.write(other) }
        assertThrows(IllegalArgumentException::class.java) { WorkspaceDocument.snapshot(other) }
        assertThrows(IllegalArgumentException::class.java) { store.write(safe.copy(spaces = safe.spaces + p)) }
        assertEquals(safe, store.read())
    }

    @Test fun addedPrivateSpacesRetainThePrivateEngineAndDisabledSuggestions() {
        val normal = Preferences(showSuggestions = true, privateEngine = Engine.DuckDuckGo, engine = Engine.Google)
        val start = Session.privateSession(normal)
        val child = start.addSpace(start.activeId)
        val other = child.addSpace()
        assertTrue(other.spaces.all { it.privateMode && !it.saveHistory && it.cleanup == Cleanup.Never })
        assertTrue(other.spaces.all { it.engine == Engine.DuckDuckGo })
        assertFalse(other.settings.showSuggestions || other.settings.suggestHistory)
        assertTrue(other.resolve("blue waves")!!.contains("duckduckgo.com"))
        assertTrue(normal.showSuggestions && normal.suggestHistory)
    }

    @Test fun workspaceOmitsDeviceAndVisitInformation() {
        val tab = Tab.web("https://example.com")
        val s = Space().add(tab).visited("https://test.example/", "Not exported")
        val doc = WorkspaceDocument.snapshot(Session(spaces = listOf(s)))
        assertFalse(doc.json().contains("test.example"))
        assertFalse(doc.json().contains("settings"))
        val read = WorkspaceDocument.read(doc.json()).asSession()
        assertEquals(tab, read.active.selected)
        assertEquals(s.id, read.active.id)
    }

    @Test fun closingPartOfSplitUnpairsSurvivorAndRestoreKeepsIdentity() {
        val a = Tab.web("https://example.com/")
        val b = Tab.web("https://example.org/")
        val pair = Space(tabs = listOf(a, b)).split(a.id, b.id)
        assertNotNull(pair.selected!!.splitId)
        val left = pair.remove(setOf(b.id))
        assertNull(left.selected!!.splitId)
        assertEquals(b.id, left.archive.single().tab.id)
        val back = left.restore(b.id)
        assertTrue(back.archive.isEmpty())
        assertEquals(b.id, back.selectedId)
        assertNull(back.selected!!.splitId)
    }

    @Test fun currentPinsAndSavedSurviveCleanup() {
        val rows = List(5) { Tab.web("https://example.org/$it").copy(lastUsed = 0) }
        val space = Space(tabs = rows).place(rows[1].id, Placement.Saved).place(rows[2].id, Placement.Pinned)
        assertEquals(5, space.clear(true, 1L).tabs.size)
        assertEquals(3, space.clear(true, 86_400_000L).tabs.size)
        assertEquals(2, space.clear(false).tabs.size)
        assertEquals(5, space.copy(cleanup = Cleanup.Never).clear(true, Long.MAX_VALUE).tabs.size)
    }

    @Test fun foldersPromoteChildrenOnRemoval() {
        val outer = Folder()
        val inner = Folder(parentId = outer.id)
        val space = Space(folders = listOf(outer, inner))
        val flat = space.place(space.selectedId!!, Placement.Saved, inner.id).ungroup(inner.id)
        assertEquals(outer.id, flat.selected!!.folderId)
        assertEquals(null, flat.ungroup(outer.id).selected!!.folderId)
    }

    @Test fun movingTabsAndTreesDoesNotDuplicateIdsOrArchive() {
        val original = Space()
        val s = Session(spaces = listOf(original)).addSpace(original.id).addSpace()
        val target = s.active
        val tab = target.selected!!
        val moved = s.moveTab(tab.id, original.id)
        assertEquals(1, moved.spaces.sumOf { it.tabs.count { it.id == tab.id } })
        assertTrue(moved.active.archive.isEmpty())
        assertEquals(listOf(target.id, original.id, s.spaces[1].id),
            s.moveSpace(target.id, -1).orderedSpaces.map { it.id })
        assertEquals(listOf(target), s.deleteSpace(original.id).spaces)
        assertEquals(s.activeId, s.deleteSpace(original.id).deleteSpace(target.id).activeId)
    }

    @Test fun malformedAddressesAreNotSentToASearchProviderOrSaved() {
        val session = Session()
        assertNull(session.resolve("user:password@example.org"))
        assertEquals("https://www.google.com/search?q=site%3Aexample.org+contact%40example.org",
            Address.fromInput("site:example.org contact@example.org", Engine.Google))
        assertNull(session.resolve("https://user:password@example.org"))
        assertNull(session.resolve("HTTP://user:password@not a host"))
        val oversized = "https://example.org/?q=" + "[".repeat(3000)
        assertFalse(Address.isWeb(oversized))
        assertNull(session.resolve(oversized))
        assertEquals("https://[::1]/?q=%5B%5D", session.resolve("https://[::1]/?q=[]"))
    }

    @Test fun disablingHistoryAlsoSuppressesTheHostIndex() {
        val space = Space(saveHistory = false).visited("https://example.org", "Example")
        assertTrue(space.history.isEmpty())
        assertTrue(space.websites.isEmpty())
    }

    @Test fun aHostLeavesTheIndexWithItsLastVisit() {
        val both = Space().visited("https://example.org/1", "One").visited("https://example.org/2", "Two")
        val one = both.keepingHistory { it.title == "One" }
        assertEquals(setOf("example.org"), one.websites)
        assertTrue(one.keepingHistory { false }.websites.isEmpty())
    }

    @Test fun historyCapacityAndStartupDoNotLeaveUnrelatedHostRecords() {
        val recent = List(1999) { Visit("https://example.org/$it", "Recent") }
        val full = Space(history = recent + Visit("https://old.example", "Old"),
            websites = setOf("old.example", "example.org"))
        val next = full.visited("https://example.org/new", "New")
        assertEquals(setOf("example.org"), next.websites)
        assertTrue(full.copy(history = emptyList()).retain(now()).websites.isEmpty())
    }

    @Test fun urlsAndSearchNeverLaunchArbitrarySchemes() {
        assertEquals("https://example.com", Address.direct("example.com"))
        assertEquals("http://localhost:8080/a", Address.direct("http://localhost:8080/a"))
        assertEquals("https://xn--bcher-kva.example", Address.direct("bücher.example"))
        assertEquals("https://example.com/?q=a%7Cb%25#%7Bx%7D", Address.direct("https://example.com/?q=a|b%#{x}"))
        assertNull(Address.direct("https://example.com|user@site.test/"))
        assertFalse(Address.isWeb("https://example.com/" + "x".repeat(8192)))
        assertNull(Address.direct("file:///etc/passwd"))
        assertNull(Address.direct("javascript:alert(1)"))
        assertNull(Address.direct("https://user:pass@example.com"))
        assertEquals("https://duckduckgo.com/?q=red+%26+blue", Address.fromInput("red & blue", Engine.DuckDuckGo))
        assertNull(Address.fromInput("  ", Engine.Google))
    }
}
