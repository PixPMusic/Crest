// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

// A null selection is absent from both legacy sessions and current checkpoints.
// Space() would otherwise seed it with the ID of a newly generated Start Page.
internal val sessionJson = GsonBuilder()
    .registerTypeAdapter(Space::class.java, InstanceCreator<Space> { Space(selectedId = null) })
    .create()

/** A single writer owns the file. Publish a complete session only after flushing its bytes. */
class SessionStore(private val file: File) {
    fun read(): Session {
        if (!file.exists()) return Session()
        return file.reader().use { sessionJson.fromJson(it, Session::class.java) }.also { it.validateNormal() }
    }

    fun write(session: Session) {
        session.validateNormal()
        writeDocument(session)
    }

    internal fun writeDocument(session: Any) {
        val next = File(file.parentFile, file.name + ".next")
        FileOutputStream(next).use { stream ->
            val writer = stream.bufferedWriter()
            sessionJson.toJson(session, writer)
            writer.flush()
            stream.fd.sync()
        }
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

internal fun Look.validateLook() {
    require(name.length <= 128 && symbol.length <= 128 && shape.length <= 64)
    require(colors.size in 1..5 && colors.all { it in 0..0xffffff })
    require(accent in 0..0xffffff && field in 0..0xffffff && (secondaryAccent == null || secondaryAccent in 0..0xffffff))
    require(angle in 0f..360f && texture in 0f..1f && intensity in 0f..1f && scale in .35f..2f)
    require(gradient in setOf("Linear", "Radial", "Angular") && text in setOf("Light", "Dark", "Automatic"))
    require(pattern in setOf("Solid", "Stripes", "Dots", "Rings"))
}

internal fun Session.validateNormal() {
    require(schema == 1 && spaces.isNotEmpty() && spaces.any { it.id == activeId })
    require(spaces.none { it.privateMode }) { "Private Spaces cannot be persisted" }
    val ids = hashSetOf<UUID>()
    fun register(id: String) {
        val value = UUID.fromString(id)
        require(id.equals(value.toString(), ignoreCase = true) && ids.add(value))
    }
    spaces.forEach { space ->
        register(space.id)
        require(space.parentId == null || spaces.any { it.id == space.parentId && it.parentId == null })
        space.look.validateLook()
        val folders = space.folders.associateBy { it.id }
        val splitIds = space.tabs.mapNotNull { it.splitId }.distinct()
        splitIds.forEach(::register)
        space.splitStyles.forEach { (id, style) ->
            require(id in splitIds)
            require(style.title.orEmpty().length <= 1024 && style.emoji.orEmpty().length <= 32)
            require(style.tint == null || style.tint in 0..0xffffff)
        }
        require(space.selectedId == null || space.selected != null || viewedSpace(space.id)?.selected != null)
        space.folders.forEach { folder ->
            register(folder.id)
            val ancestors = hashSetOf(folder.id)
            var parent = folder.parentId
            while (parent != null) {
                require(ancestors.add(parent) && ancestors.size <= MAX_FOLDER_DEPTH)
                val ancestor = requireNotNull(folders[parent])
                require(ancestor.placement == folder.placement && !ancestor.isGroup)
                parent = ancestor.parentId
            }
        }
        space.tabs.forEach { tab ->
            register(tab.id)
            require(tab.splitWeight == null || (tab.splitId != null && tab.splitWeight > 0 && tab.splitWeight <= 1f))
            require(tab.folderId == null || folders[tab.folderId]?.placement == tab.placement)
            require(tab.kind != Kind.Web || Address.isWeb(tab.url))
        }
    }
}
