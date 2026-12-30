// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Selection applies to website tabs in exactly one Space. Nothing is persisted until
 * the user chooses an operation. Revalidate before applying a captured action. */
internal val Space.webIds: Set<String>
    get() = tabs.filter { it.kind == Kind.Web }.mapTo(linkedSetOf()) { it.id }

internal fun Space.members(ids: Set<String>): List<Tab> =
    orderedTabs.filter { it.kind == Kind.Web && it.id in ids }.takeIf { it.size == ids.size }.orEmpty()

private fun Space.completeSplits(ids: Set<String>) =
    tabs.filter { it.splitId != null }.groupBy { it.splitId!! }
        .filterValues { rows -> rows.all { it.id in ids } }.keys

/** Moving every member within the current section keeps a split together. A partial
 * selection detaches only the selected members, leaving unrelated cards intact. */
internal fun Space.fileTabs(ids: Set<String>, placement: Placement, folder: Folder? = null): Space {
    if (members(ids).isEmpty() || (folder != null && (folder !in folders || folder.placement != placement))) return this
    val keep = if (placement == Placement.Open) completeSplits(ids) else emptySet()
    val next = tabs.map { t ->
        if (t.id !in ids) t else t.copy(placement = placement, folderId = folder?.id,
            root = if (placement == Placement.Open) null else t.root ?: t.url,
            splitId = t.splitId?.takeIf { it in keep }, splitWeight = t.splitWeight?.takeIf { t.splitId in keep })
    }
    return copy(tabs = next).normalizeSplits()
}

internal fun Space.newTabFolder(ids: Set<String>, folder: Folder): Space {
    if (members(ids).isEmpty() || folders.any { it.id == folder.id } || folder.placement == Placement.Pinned) return this
    return copy(folders = folders + folder).fileTabs(ids, folder.placement, folder)
}

internal fun Space.combine(ids: Set<String>): Space {
    val selected = members(ids)
    if (selected.size !in 2..4 || selected.any { it.splitId != null }) return this
    val initial = selected.firstOrNull { it.id == selectedId } ?: selected.first()
    // Joining creates a working copy of a pin or saved tab. Selecting the original first
    // would change its timestamp and wake a deliberately unloaded shortcut.
    val others = selected.filterNot { it.id == initial.id }
    val pair = split(initial.id, others.first().id)
    return others.drop(1).fold(pair) { s, tab -> s.split(requireNotNull(s.selectedId), tab.id) }
}

internal fun Space.separateGroups(ids: Set<String>): Space {
    val groups = members(ids).mapNotNullTo(hashSetOf()) { it.splitId }
    if (groups.isEmpty()) return this
    return copy(tabs = tabs.map { if (it.splitId in groups) it.copy(splitId = null, splitWeight = null) else it })
        .normalizeSplits()
}

internal fun Space.unloadTabs(ids: Set<String>): Space {
    if (members(ids).isEmpty()) return this
    return copy(tabs = tabs.map { t ->
        if (t.id in ids) t.copy(asleep = true, splitId = null, splitWeight = null) else t
    }, selectedId = selectedId?.takeUnless { it in ids }).normalizeSplits()
}

internal fun Space.duplicateTabs(ids: Set<String>, first: Boolean): Space {
    val copies = members(ids).map { tab ->
        tab.copy(id = newId(), placement = Placement.Open, folderId = null, splitId = null, splitWeight = null,
            root = null, keepLoaded = false, asleep = false, lastUsed = now())
    }
    if (copies.isEmpty()) return this
    return copy(tabs = if (first) copies + tabs else tabs + copies, selectedId = copies.first().id)
}

internal fun Session.moveTabs(ids: Set<String>, destination: String): Session {
    val target = viewedSpace(destination) ?: return this
    val source = active
    if (target.id == source.id || source.privateMode != target.privateMode) return this
    val shared = target.pins.mapTo(hashSetOf()) { it.id }
    val items = source.members(ids).filterNot { it.id in shared }
    if (items.isEmpty()) return this
    val moving = items.mapTo(hashSetOf()) { it.id }
    val keep = source.completeSplits(moving)
    val arrivals = items.map { t ->
        if (t.splitId in keep) t.copy(folderId = null)
        else t.copy(folderId = null, splitId = null, splitWeight = null)
    }
    return change(source.id) { it.remove(moving, archiveTabs = false) }.change(destination) { s ->
        s.copy(tabs = s.tabs + arrivals, selectedId = s.selectedId ?: arrivals.first().id,
            splitStyles = s.splitStyles + source.splitStyles.filterKeys { it in keep })
    }
}
