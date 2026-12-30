// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pauldavis.crest.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Test only the bundled sample and unique cache files. Never read the installed session. */
@RunWith(AndroidJUnit4::class)
class WorkspaceFileTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun nativeSuperCopyHonorsThePreferenceAndEscapesMarkdown() {
        val url = "https://example.com/a?utm_source=hi&b=%3F&fbclid=34&b=2#x"
        val cleaned = "https://example.com/a?b=%3F&b=2#x"
        assertEquals(url, Address.forCopy(url, clearTracking = false))
        assertEquals(cleaned, Address.forCopy(url, clearTracking = true))
        assertEquals("[a\\[b\\]]($cleaned)", Address.forCopy(url, clearTracking = true, title = "a[b]"))
    }

    @Test fun nativeCheckpointKeepsPageIdentitiesAndTheLocalArchiveAcrossRestarts() {
        val initial = context.assets.open("example-spaces.json").use { WorkspaceDocument.read(it).asSession() }
        val file = File.createTempFile("crest-session-", ".json", context.cacheDir)
        try {
            val store = CoreWorkspaceStore(file)
            store.save(initial)
            val restored = CoreWorkspaceStore(file).read()
            assertEquals(initial.active.tabs.map { it.id to it.url }, restored.active.tabs.map { it.id to it.url })
            assertEquals(initial.active.splitStyles, restored.active.splitStyles)
            val ids = restored.active.tabs.take(2).mapTo(hashSetOf()) { it.id }
            val closed = restored.change(restored.activeId) { it.remove(ids) }
            store.save(closed)
            val reopened = CoreWorkspaceStore(file).read()
            assertEquals(restored.active.webIds - ids, reopened.active.webIds)
            assertEquals(ids, reopened.active.archive.mapTo(hashSetOf()) { it.tab.id })
        } finally {
            file.delete()
        }
    }

    @Test fun nativeCheckpointKeepsSharedSelectionAndDormantLocalPins() {
        val pin = Tab.web("https://example.org/").copy(placement = Placement.Pinned)
        val local = Tab.web("https://example.com/").copy(placement = Placement.Pinned)
        val primary = Space(tabs = listOf(pin))
        val child = Space(parentId = primary.id, tabs = listOf(local), selectedId = pin.id)
        val initial = Session(spaces = listOf(primary, child), activeId = child.id)
        val file = File.createTempFile("crest-pins-", ".json", context.cacheDir)
        try {
            val store = CoreWorkspaceStore(file)
            store.save(initial)
            val shared = CoreWorkspaceStore(file).read()
            assertEquals(pin.id, shared.active.selected?.id)
            assertEquals(local.id, shared.spaces.last().pins.single().id)
            store.save(shared.separatePinnedTabs(child.id, true))
            val separate = CoreWorkspaceStore(file).read()
            assertEquals(local.id, separate.active.pins.single().id)
            store.save(separate.separatePinnedTabs(primary.id, false))
            assertEquals(pin.id, CoreWorkspaceStore(file).read().active.pins.single().id)
        } finally {
            file.delete()
        }
    }

    @Test fun oversizedEscapesAreRejectedBeforeTheNextCheckpoint() {
        val file = File.createTempFile("crest-links-", ".json", context.cacheDir)
        try {
            val store = CoreWorkspaceStore(file)
            val session = Session()
            store.save(session)
            assertNull(session.resolve("https://example.org/?q=" + "[".repeat(3000)))
            val safe = requireNotNull(session.resolve("https://example.org/?q=[]"))
            store.save(session.change(session.activeId) { it.add(Tab.web(safe)) })
            assertEquals(safe, CoreWorkspaceStore(file).read().active.selected?.url)
        } finally {
            file.delete()
        }
    }

    @Test fun bundledExampleRoundTripsThroughAnAndroidFileAndImportsAsANewSpace() {
        val source = context.assets.open("example-spaces.json").use { WorkspaceDocument.read(it).asSession() }
        val original = source.active
        assertEquals("Research", original.name)
        assertEquals(4, original.tabs.size)
        assertEquals("Reference", original.folders.single().name)
        assertEquals(listOf("www.w3.org", "example.com"),
            original.cards(original.selectedId!!).map { Address.host(it.url) })
        val cache = File.createTempFile("crest-test-", ".json", context.cacheDir)
        try {
            cache.bufferedWriter().use { it.write(WorkspaceDocument.snapshot(source).json()) }
            val restored = cache.inputStream().use { WorkspaceDocument.read(it).asSession() }
            assertEquals(original, restored.active)
            val copy = restored.importCopies().single()
            assertNotEquals(original.id, copy.id)
            assertFalse(copy.webIds.any { it in original.webIds })
            assertNotEquals(original.folders.single().id, copy.folders.single().id)
            val group = requireNotNull(copy.selected!!.splitId)
            assertNotEquals(original.selected!!.splitId, group)
            assertEquals("Standards", copy.splitStyles.getValue(group).title)
            assertEquals(listOf(.55f, .45f), copy.cards(copy.selectedId!!).map { it.splitWeight })
            assertTrue(copy.tabs.single { it.placement == Placement.Saved }.asleep)
            assertTrue(copy.tabs.single { it.placement == Placement.Pinned }.asleep)
            Session(spaces = listOf(original, copy)).validateNormal()
        } finally {
            cache.delete()
        }
    }

    @Test fun theInstalledApkContainsReadableCopyrightAndLicenseDocuments() {
        val assets = context.assets
        for ((name, marker) in mapOf("NOTICE" to "Paul Davis", "LICENSE" to "Mozilla Public License",
            "TRADEMARKS.md" to "trademark policy", "THIRD_PARTY_NOTICES.md" to "Crest",
            "DotNet-LICENSE.txt" to ".NET Foundation", "AlloVariable-OFL.txt" to "SIL OPEN FONT LICENSE", "HeraldicArtworkCredits.txt" to "Lorc",
            "Apache-2.0.txt" to "Apache License")) {
            val content = assets.open(name).bufferedReader().use { it.readText() }
            assertTrue(name, content.contains(marker, ignoreCase = true))
        }
    }
}
