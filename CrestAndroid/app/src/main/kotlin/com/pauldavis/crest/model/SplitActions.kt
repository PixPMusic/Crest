// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Restore a closed group only while all of its archived tabs are still available.
 * Preserve subsequent edits to unrelated tabs and folders, including a new selection. */
internal fun Space.restoreSplit(before: Space, group: String): Space {
    val cards = before.tabs.filter { it.splitId == group }
    if (cards.size !in 2..4 || tabs.any { it.splitId == group }) return this
    return undoRemoval(before, cards.mapTo(hashSetOf()) { it.id })
}

/** Moving a split as one item never files half of it into another folder. */
internal fun Space.moveSplit(group: String, target: String): Space {
    val anchor = tab(target)?.takeIf { it.splitId != group && it.placement == Placement.Open } ?: return this
    val cards = tabs.filter { it.splitId == group }
    if (cards.size !in 2..4 || cards.any { it.placement != Placement.Open }) return this
    val following = tabs.indexOf(cards.first()) < tabs.indexOf(anchor)
    val remaining = tabs.filterNot { it.splitId == group }.toMutableList()
    val adjacent = this.cards(anchor.id)
    val insertion = if (following) remaining.indexOf(adjacent.last()) + 1 else remaining.indexOf(adjacent.first())
    remaining.addAll(insertion, cards.map { it.copy(folderId = anchor.folderId) })
    return copy(tabs = remaining)
}
