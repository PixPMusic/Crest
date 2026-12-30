// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.Strictness
import java.io.InputStream
import java.io.ByteArrayOutputStream

/** Local workspace without private Spaces, history, cookies or preferences. */
data class WorkspaceDocument(val schema: Int = 1, val spaces: List<Workspace>) {
    data class Workspace(val id: String, val name: String, val parentId: String?, val look: Look,
                         val folders: List<Folder>, val tabs: List<Tab>,
                         val splitStyles: Map<String, SplitStyle>? = null, val separatesPinnedTabs: Boolean = false)

    fun json(): String = codec.toJson(this).also { require(it.toByteArray().size <= MAX_BYTES) }

    fun asSession(): Session {
        require(schema == 1 && spaces.size in 1..MAX_SPACES)
        val result = Session(spaces = spaces.map { source ->
            require(source.name.length <= 200 && source.tabs.size <= MAX_WEB_TABS && source.folders.size <= MAX_FOLDERS)
            source.look.validateLook()
            source.folders.forEach {
                require(it.name.isNotBlank() && it.name.length <= 500 && it.emoji.orEmpty().length <= 32)
                require(it.placement == Placement.Saved || it.placement == Placement.Open)
                require(it.tint == null || it.tint in 0..0xffffff)
            }
            source.tabs.forEach {
                require(it.kind == Kind.Web && it.url.length <= 8192 && Address.isWeb(it.url))
                require(it.root == null || Address.isWeb(it.root))
                require(it.title.length <= 65_536 && it.alias.orEmpty().length <= 1024 && it.emoji.orEmpty().length <= 32)
                require(it.zoom == null || it.zoom in 50..250)
                requireNotNull(it.placement)
            }
            require(source.tabs.count { it.placement == Placement.Pinned } <= MAX_PINS)
            val grouped = source.tabs.filter { it.splitId != null }.groupBy { it.splitId }
            grouped.values.forEach { cards ->
                require(cards.size in 2..4 && cards.all {
                    it.placement != Placement.Pinned && it.placement == cards.first().placement &&
                        it.folderId == cards.first().folderId && !it.asleep
                })
            }
            require(source.splitStyles.orEmpty().keys.all { it in grouped })
            require(source.tabs.none { it.placement == Placement.Pinned && it.folderId != null })
            val tabs = source.tabs.ifEmpty { listOf(Tab()) }
            Space(id = source.id, name = source.name, parentId = source.parentId, look = source.look,
                tabs = tabs, folders = source.folders, splitStyles = source.splitStyles.orEmpty(),
                separatesPinnedTabs = source.parentId == null && source.separatesPinnedTabs).normalizeSplits()
        }, onboarded = true)
        result.validateNormal()
        return result
    }

    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
        private val codec = GsonBuilder().setStrictness(Strictness.STRICT).create()

        fun snapshot(session: Session): WorkspaceDocument {
            session.validateNormal()
            return WorkspaceDocument(spaces = session.spaces.map { space ->
                Workspace(space.id, space.name, space.parentId, space.look, space.folders,
                    space.tabs.filter { it.kind == Kind.Web }, space.splitStyles.takeIf { it.isNotEmpty() },
                    space.separatesPinnedTabs)
            })
        }

        fun read(input: InputStream): WorkspaceDocument {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= MAX_BYTES)
                output.write(buffer, 0, count)
            }
            return read(output.toByteArray().decodeToString(throwOnInvalidSequence = true))
        }

        fun read(text: String): WorkspaceDocument {
            require(text.length <= MAX_BYTES && text.toByteArray().size <= MAX_BYTES)
            val root = requireNotNull(codec.fromJson(text, JsonObject::class.java))
            if (root.has("format")) return CrestBrowserData.read(root)
            fun JsonObject.requirePublicRecord() {
                for (key in listOf("privateMode", "isPrivate")) {
                    val flag = get(key) ?: continue
                    require(flag.isJsonPrimitive && flag.asJsonPrimitive.isBoolean && !flag.asBoolean)
                }
            }
            root.requirePublicRecord()
            require(root.get("schema")?.toString() == "1")
            val spaces = requireNotNull(root.getAsJsonArray("spaces"))
            require(spaces.size() in 1..MAX_SPACES)
            // Data classes with a zero-argument constructor can invent new IDs for missing
            // fields. Require the stable IDs and reject accidental private exports before binding.
            spaces.forEach { item ->
                val space = item.asJsonObject
                space.requirePublicRecord()
                require(space.get("id")?.asJsonPrimitive?.isString == true)
                for (collection in listOf("tabs", "folders")) {
                    val records = requireNotNull(space.getAsJsonArray(collection))
                    require(records.size() <= if (collection == "tabs") MAX_WEB_TABS else MAX_FOLDERS)
                    records.forEach {
                        it.asJsonObject.requirePublicRecord()
                        require(it.asJsonObject.get("id")?.asJsonPrimitive?.isString == true)
                    }
                }
            }
            return codec.fromJson(root, WorkspaceDocument::class.java)
        }
    }
}

/** File imports never share identities with the original Spaces. */
internal fun Session.importCopies(): List<Space> {
    validateNormal()
    // Cleanup starts when the copy arrives, even for a file exported on an older device.
    val imported = now()
    val mapping = mutableMapOf<String, String>()
    fun id(source: String) = mapping.getOrPut(source, ::newId)
    return spaces.map { s ->
        s.copy(id = id(s.id), parentId = s.parentId?.let(::id), selectedId = s.selectedId?.let(::id),
            splitStyles = s.splitStyles.mapKeys { id(it.key) },
            folders = s.folders.map { f -> f.copy(id = id(f.id), parentId = f.parentId?.let(::id)) },
            tabs = s.tabs.map { t -> t.copy(id = id(t.id), folderId = t.folderId?.let(::id), splitId = t.splitId?.let(::id), lastUsed = imported) })
    }
}
