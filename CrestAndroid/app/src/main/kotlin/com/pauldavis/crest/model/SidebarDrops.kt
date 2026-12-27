// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Reserved section targets cannot collide with tab, folder or split UUIDs. */
internal const val DROP_PINS = "pins"
internal const val DROP_SAVED = "saved"
internal const val DROP_OPEN = "open"

/** The currently visible row may have been moved or removed since a drag began.
 * Resolve its identity again before changing the workspace. */
internal fun Space.drop(source: String, destination: String, position: DropPosition = DropPosition.Inside): Space {
    if (source == destination) return this
    if (folders.any { it.id == source }) return moveFolder(source, destination, position)
    val item = tab(source)
    val group = if (item == null) tabs.filter { it.splitId == source } else emptyList()
    if (item == null && group.size !in 2..4) return this
    val folder = folders.find { it.id == destination }
    val section = when (destination) {
        DROP_PINS -> Placement.Pinned
        DROP_SAVED -> Placement.Saved
        DROP_OPEN -> Placement.Open
        else -> folder?.placement
    }
    if (section != null) {
        val next = when {
            item != null -> place(item.id, section, folder?.id)
            section == Placement.Open -> fileTabs(group.mapTo(hashSetOf()) { it.id }, section, folder)
            else -> return this
        }
        return if (folder != null) next.changeFolder(folder.id) { it.copy(expanded = true) } else next
    }
    val target = tab(destination)
    if (target != null) return if (item != null) reorder(source, destination) else moveSplit(source, destination)
    val anchor = tabs.firstOrNull { it.splitId == destination } ?: return this
    if (item == null) return moveSplit(source, anchor.id)
    // The row represents exactly one card. Leave its siblings behind and let the
    // destination keep its name, tint, folder and identity. A full group rejects the
    // operation before the source is detached.
    if (item.kind != Kind.Web || item.splitId == destination || cards(anchor.id).size >= 4) return this
    val detached = separate(item.id, all = false)
    if (!detached.canSplit(item.id, anchor.id)) return this
    val joined = detached.split(item.id, anchor.id).styleSplit(destination) { it.copy(collapsed = false) }
    return if (selectedId == item.id) joined else joined.copy(selectedId = selectedId)
}
