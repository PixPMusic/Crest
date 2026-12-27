// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest

import com.pauldavis.crest.model.*
import org.junit.Assert.*
import org.junit.Test

class CrestBrowserDataTest {
    private fun file(name: String) = java.io.File(
        "../../CrestCore/tests/CrestCore.Tests/Portability/Fixtures/archive-$name/data.json"
    ).readText()

    @Test fun readingAnUpstreamFileCopiesOnlyTheWorkspace() {
        listOf("version-one", "version-two", "current").forEach { fixture ->
            val source = file(fixture)
            val doc = WorkspaceDocument.read(source)
            val space = doc.asSession().active
            assertEquals("Portable Work", space.name)
            assertEquals(2, space.tabs.size)
            assertEquals(listOf(Placement.Pinned, Placement.Saved), space.tabs.map { it.placement })
            assertEquals("https://example.com/private#section", space.tabs.first().root)
            assertEquals(2, space.folders.size)
            assertEquals(space.folders.last().id, space.tabs.last().folderId)
            if (fixture == "version-one") {
                assertTrue(space.folders.all { it.parentId == null && it.expanded && it.placement == Placement.Saved })
                assertEquals(0x386ba3, space.folders.first().tint)
            } else {
                assertEquals(space.folders.first().id, space.folders.last().parentId)
                assertFalse(space.folders.last().expanded)
            }
            assertTrue(space.archive.isEmpty() && space.history.isEmpty())
            assertNull(space.engine)
            assertFalse(doc.json().contains("example.net/closed"))
            assertFalse(doc.json().contains("Kagi"))
            assertTrue(space.tabs.none { source.contains(it.id, ignoreCase = true) })
            assertEquals(doc.spaces, WorkspaceDocument.read(doc.json()).spaces)
        }
    }

    @Test fun upstreamSplitBringsTitleIconTintAndBothUrls() {
        val imported = WorkspaceDocument.read(file("split")).asSession().importCopies().single()
        val key = imported.selected!!.splitId!!
        assertEquals("Portable Pair", imported.splitStyles[key]?.title)
        assertEquals("👨🏽‍💻", imported.splitStyles[key]?.emoji)
        assertEquals(0x388ac2, imported.splitStyles[key]?.tint)
        assertEquals(2, imported.cards(imported.selectedId!!).size)
        assertEquals(listOf("https://example.com/first","https://example.com/second"), imported.tabs.map { it.url })
    }

    @Test fun rejectsFutureForeignPrivateMissingAndMismatchedRecords() {
        fun reject(edit: (com.google.gson.JsonObject, com.google.gson.JsonObject) -> Unit) {
            val root = com.google.gson.JsonParser.parseString(file("current")).asJsonObject
            edit(root, root.getAsJsonArray("spaces")[0].asJsonObject)
            assertTrue(runCatching { WorkspaceDocument.read(root.toString()).asSession() }.isFailure)
        }
        reject { root, _ -> root.addProperty("format", "other") }
        reject { root, _ -> root.addProperty("schemaVersion", 6) }
        reject { _, s -> s.addProperty("isPrivate", true) }
        reject { _, s -> s.addProperty("name", 1) }
        reject { _, s -> s.getAsJsonArray("tabs")[0].asJsonObject.addProperty("url", "file:///example") }
        reject { _, s -> s.getAsJsonArray("tabs")[0].asJsonObject.addProperty("savedURL", "https://user:secret@example.org/") }
        reject { _, s -> s.getAsJsonArray("tabs")[0].asJsonObject.remove("id") }
        reject { _, s -> s.getAsJsonArray("tabs")[1].asJsonObject.addProperty("folderID", newId()) }
        reject { _, s -> s.getAsJsonArray("tabs")[1].asJsonObject.addProperty("splitGroupID", newId()) }
        reject { _, s -> s.getAsJsonArray("folders")[0].asJsonObject.addProperty("parentID", s.getAsJsonArray("folders")[1].asJsonObject["id"].asString) }
    }

    @Test fun bundledSampleLoadsWithNewIdentityAndAFullCleanupInterval() {
        val example = java.io.File("src/main/assets/example-spaces.json")
        val doc = example.inputStream().use { WorkspaceDocument.read(it) }
        val time = now()
        val imported = doc.asSession().importCopies().single()
        assertNotEquals(doc.spaces.single().id, imported.id)
        assertEquals("Research", imported.name)
        assertEquals(4, imported.tabs.size)
        assertEquals(2, imported.cards(imported.selectedId!!).size)
        assertEquals("Standards", imported.splitStyles[imported.selected!!.splitId]!!.title)
        assertTrue(imported.tabs.all { it.lastUsed >= time })
        assertEquals(imported, imported.clear(true, time + 3600000L))
        assertEquals(templates[1], imported.look)
        Session(spaces = listOf(imported)).validateNormal()
    }
}
