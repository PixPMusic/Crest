// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.google.gson.JsonParser
import com.pauldavis.crest.model.*
import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class ExchangeTest {
    private val folder = Folder(name = "Research", placement = Placement.Open)
    private val first = Tab.web("https://example.com/")
    private val second = Tab.web("https://example.org/")
    private val original = Space(folders = listOf(folder), tabs = listOf(first, second))
        .split(first.id, second.id).fileTab(first.id, folder)
    private val session = Session(spaces = listOf(original)).addSpace(original.id)
    private val doc = WorkspaceDocument.snapshot(session)

    @Test fun importedCopiesPreserveRelationshipsAndCreateNewIds() {
        val input = ByteArrayInputStream(doc.json().toByteArray())
        val roundTrip = WorkspaceDocument.read(input).asSession()
        assertEquals(original.tabs, roundTrip.active.tabs)
        assertEquals(original.id, roundTrip.spaces[1].parentId)
        val copy = roundTrip.importCopies()
        val parent = copy.first()
        assertNotEquals(original.id, parent.id)
        assertEquals(parent.id, copy.last().parentId)
        assertEquals(2, parent.tabs.size)
        val pair = parent.tabs.map { it.splitId }.distinct().single()
        assertNotNull(pair)
        assertNotEquals(original.selected?.splitId, pair)
        assertEquals(parent.folders.single().id, parent.selected?.folderId)
        assertTrue(parent.tabs.all { it.folderId == parent.folders.single().id })
        assertEquals(first.url, parent.selected?.url)
        val joined = session.copy(spaces = session.spaces + copy)
        joined.validateNormal()
    }

    @Test fun allThemeTemplatesRoundTrip() {
        for (look in templates) {
            val s = Session(spaces = listOf(Space(look = look)))
            val decoded = WorkspaceDocument.read(WorkspaceDocument.snapshot(s).json()).asSession()
            assertEquals(look, decoded.active.look)
        }
    }

    @Test fun rejectsMissingIdentityNonWebUrlsAndOutOfRangeValues() {
        fun bad(edit: (com.google.gson.JsonObject) -> Unit) {
            val root = JsonParser.parseString(doc.json()).asJsonObject
            edit(root.getAsJsonArray("spaces").first().asJsonObject)
            assertTrue(runCatching { WorkspaceDocument.read(root.toString()).asSession() }.isFailure)
        }
        bad { it.addProperty("privateMode", true) }
        bad { it.addProperty("isPrivate", true) }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("privateMode", true) }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("root", "") }
        bad { it.addProperty("id", "1-2-3-4-5") }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.remove("id") }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("kind", "Other") }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("placement", "missing") }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("url", "file:///example.txt") }
        bad { it.getAsJsonArray("tabs").first().asJsonObject.addProperty("zoom", 0) }
        bad { it.getAsJsonArray("folders").first().asJsonObject.addProperty("id", first.id) }
        bad { it.getAsJsonArray("folders").first().asJsonObject.addProperty("parentId", folder.id) }
        bad { it.getAsJsonObject("look").remove("shape") }
        bad { it.getAsJsonObject("look").addProperty("angle", 1e30) }
        bad { it.getAsJsonObject("look").addProperty("texture", -1) }
        bad { it.getAsJsonObject("look").getAsJsonArray("colors").add(-12) }
        bad { it.remove("name") }
    }

    @Test fun streamAndTextInputsShareLimitAndRejectUnsupportedSchemas() {
        val limit = WorkspaceDocument.MAX_BYTES
        val bytes = ByteArray(limit + 2048) { 32 }
        val stream = ByteArrayInputStream(bytes)
        assertThrows(IllegalArgumentException::class.java) { WorkspaceDocument.read(stream) }
        assertThrows(IllegalArgumentException::class.java) { WorkspaceDocument.read("x".repeat(limit + 1)) }
        val unsupported = doc.copy(schema = 2)
        assertThrows(IllegalArgumentException::class.java) { WorkspaceDocument.read(unsupported.json()) }
        assertThrows(IllegalArgumentException::class.java) { unsupported.asSession() }
        assertThrows(IllegalArgumentException::class.java) { WorkspaceDocument.read("""{"schema":1,"spaces":[]}""") }
    }

    @Test fun splitFilingMovesAPairWhileSavingOneDetachesTheOther() {
        assertTrue(original.tabs.all { it.folderId == folder.id && it.splitId != null })
        val saved = original.place(first.id, Placement.Saved)
        assertTrue(saved.tabs.all { it.splitId == null })
        assertEquals(first.url, saved.tab(first.id)?.root)
        assertEquals(folder.id, saved.tab(second.id)?.folderId)
        assertEquals(listOf(second.id, first.id), saved.reorder(first.id, second.id).tabs.map { it.id })
    }

    @Test fun neverExportHistoryDownloadsSitesOrPrivateDescendants() {
        val loaded = original.copy(websites = setOf("example.net"),
            downloads = listOf(Download(1, "https://download.example/", "file.pdf")))
            .visited("https://history.example/", "Visit")
        val doc = WorkspaceDocument.snapshot(Session(spaces = listOf(loaded))).json()
        listOf("example.net", "download.example", "history.example", "websites", "history", "settings").forEach {
            assertFalse(doc.contains(it))
        }
        val privateSession = Session.privateSession(Preferences())
        val child = privateSession.addSpace(privateSession.active.id)
        assertTrue(child.spaces.all { it.privateMode })
        assertThrows(IllegalArgumentException::class.java) { child.importCopies() }
    }
}
