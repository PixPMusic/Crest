// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Shortcuts and palette commands follow the same tab order as a toolbar swipe.
 * Start is a placeholder for an empty Space, never a numbered or recent tab. */
internal val Space.commandTabs: List<Tab>
    get() = orderedTabs

internal fun <T> List<T>.neighbor(current: T?, step: Int): T? {
    if (size < 2 || step == 0) return null
    val i = indexOfFirst { it == current }
    if (i < 0) return if (step > 0) first() else last()
    return get(Math.floorMod(i + step, size)).takeUnless { it == current }
}

internal fun Space.nextSplitTarget(id: String): Tab? {
    val tabs = commandTabs
    val index = tabs.indexOfFirst { it.id == id }
    if (index < 0) return null
    return (1 until tabs.size).firstNotNullOfOrNull { offset ->
        val other = tabs[(index + offset) % tabs.size]
        other.takeIf { canSplit(id, it.id) }
    }
}

internal fun Space.moveCard(id: String, direction: Int): Space {
    if (direction != -1 && direction != 1) return this
    return moveCardTo(id, cards(id).indexOfFirst { it.id == id } + direction)
}

/** Reorder only members of this split. The intervening tabs stay put, and
 * the columns retain their widths even if a tab moves several places. */
internal fun Space.moveCardTo(id: String, destination: Int): Space {
    val members = cards(id).toMutableList()
    val current = members.indexOfFirst { it.id == id }
    if (current < 0 || destination !in members.indices || current == destination) return this
    val group = members[current].splitId ?: return this
    members.add(destination, members.removeAt(current))
    val moved = members.iterator()
    return copy(tabs = tabs.map { row ->
        if (row.splitId == group) moved.next().copy(splitWeight = row.splitWeight) else row
    })
}
