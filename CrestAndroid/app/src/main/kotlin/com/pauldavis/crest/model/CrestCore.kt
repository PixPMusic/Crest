// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest.model

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.util.Base64

/** Web addresses and stable identities round-trip through the core's stored session. */
internal object CrestCore {
    init { System.loadLibrary("crest_jni") }

    private external fun commit(state: ByteArray, edit: ByteArray): Array<ByteArray>?
    private external fun copyLink(url: ByteArray, title: ByteArray, clean: Boolean): Array<ByteArray>?

    fun link(url: String, title: String?, clean: Boolean): String {
        val (plain, markdown) = requireNotNull(copyLink(url.toByteArray(), title.orEmpty().toByteArray(), clean))
        return (if (title == null) plain else markdown).decodeToString()
    }

    fun apply(state: ByteArray, edit: WorkspaceDocument?): Result {
        val input = edit?.let { Gson().toJson(it).toByteArray() } ?: byteArrayOf()
        val (checkpoint, view) = requireNotNull(commit(state, input))
        return Result(checkpoint, view)
    }

    class Result(val checkpoint: ByteArray, private val view: ByteArray) {
        /** Rejoin the core's web pages with this device's native pages, page
         * controls and library. Never splice data from a different Space. */
        fun project(device: Session): Session {
            val local = device.spaces.associateBy { it.id }
            val spaces = JsonParser.parseString(view.decodeToString()).asJsonArray.map { item ->
                val source = CrestBrowserData.workspace(item.asJsonObject, stable = true)
                val space = local.getValue(source.id)
                require(space.parentId == source.parentId && !space.privateMode)
                val pages = source.tabs.associateBy { it.id }
                require(pages.keys == space.webIds)
                val tabs = space.tabs.map restore@{ tab ->
                    if (tab.kind != Kind.Web) return@restore tab
                    val page = pages.getValue(tab.id)
                    tab.copy(url = page.url, root = page.root, placement = page.placement,
                        folderId = page.folderId, splitId = page.splitId)
                }
                space.copy(name = source.name, tabs = tabs, separatesPinnedTabs = source.separatesPinnedTabs)
            }
            require(spaces.size == device.spaces.size)
            return device.copy(spaces = spaces).also { it.validateNormal() }
        }
    }
}

/** The checkpoint and device-local state are committed in a single atomic rename. */
internal class CoreWorkspaceStore(private val file: File) {
    private class Disk(val device: Session, val checkpoint: String)
    private var current: CrestCore.Result? = null
    private var last: WorkspaceDocument? = null

    fun read(): Session {
        if (!file.exists()) return Session()
        val json = file.reader().use { JsonParser.parseReader(it) }.asJsonObject
        if (!json.has("checkpoint")) return SessionStore(file).read()
        val disk = sessionJson.fromJson(json, Disk::class.java)
        val result = CrestCore.apply(Base64.getDecoder().decode(disk.checkpoint), null)
        val restored = result.project(disk.device)
        current = result
        last = WorkspaceDocument.snapshot(restored)
        return restored
    }

    fun save(session: Session) {
        val snapshot = WorkspaceDocument.snapshot(session)
        val held = current
        val result = if (held != null && snapshot == last) held
            else CrestCore.apply(held?.checkpoint ?: byteArrayOf(), snapshot)
        // The checkpoint is the only persisted source of open web addresses.
        val device = session.copy(spaces = session.spaces.map { space ->
            space.copy(tabs = space.tabs.map { tab ->
                if (tab.kind == Kind.Web) tab.copy(url = "", root = null) else tab
            })
        })
        SessionStore(file).writeDocument(Disk(device, Base64.getEncoder().encodeToString(result.checkpoint)))
        current = result
        last = snapshot
    }
}
