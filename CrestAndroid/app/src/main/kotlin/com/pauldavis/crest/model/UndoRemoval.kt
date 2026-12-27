// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** The snackbar reverses the user's last removal. Reopening an item from Archive is
 * deliberately different — it restores just that item as an independent tab. */
internal fun Space.undoRemoval(before: Space, ids: Set<String>): Space {
    if (before.id != id || privateMode || before.privateMode || ids.isEmpty()) return this
    val removed = before.tabs.filter { it.id in ids }
    val archived = archive.mapTo(hashSetOf()) { it.tab.id }
    if (removed.size != ids.size || tabs.any { it.id in ids } ||
        removed.any { it.kind == Kind.Web && it.id !in archived }) return this

    val expected = before.remove(ids, archiveTabs = false)
    val foldersById = folders.associateBy { it.id }
    fun folder(tab: Tab) = tab.folderId?.takeIf { foldersById[it]?.placement == tab.placement }
    // A page can finish loading while the snackbar is on screen. Reattach split metadata
    // to existing cards without replacing more recent titles, URLs, names or navigation.
    val restorable = removed.mapNotNull { it.splitId }.toSet().filterTo(hashSetOf()) { key ->
        val survivors = before.tabs.filter { it.splitId == key && it.id !in ids }
        val kept = survivors.mapTo(hashSetOf()) { it.id }
        val current = tabs.filter { it.id in kept || it.splitId == key }
        current.map { it.id } == survivors.map { it.id } && current.all { live ->
            val prior = expected.tab(live.id)
            prior != null && live.splitId == prior.splitId && live.splitWeight == prior.splitWeight &&
                live.placement == prior.placement && live.folderId == folder(prior) && !live.asleep
        }
    }
    val original = before.tabs.associateBy { it.id }
    val restored = tabs.map { live ->
        val old = original[live.id]
        if (old != null && old.splitId in restorable)
            live.copy(splitId = old.splitId, splitWeight = old.splitWeight) else live
    }.toMutableList()
    before.tabs.forEachIndexed { index, tab ->
        if (tab.id !in ids) return@forEachIndexed
        val member = tab.splitId in restorable
        val item = tab.copy(folderId = folder(tab), splitId = if (member) tab.splitId else null,
            splitWeight = if (member) tab.splitWeight else null)
        restored.add(index.coerceAtMost(restored.size), item)
    }
    val styles = before.splitStyles.filterKeys { it in restorable && it !in expected.splitStyles } + splitStyles
    return copy(tabs = restored, archive = archive.filterNot { it.tab.id in ids }, splitStyles = styles,
        selectedId = if (selectedId == expected.selectedId) before.selectedId else selectedId).normalizeSplits()
}
