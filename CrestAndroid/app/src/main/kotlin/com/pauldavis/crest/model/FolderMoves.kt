// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** A center drop nests the folder. The top and bottom edges insert it at the
 * destination's level. Moving a folder never changes the retention policy of its tabs. */
internal enum class DropPosition { Before, Inside, After }

internal fun Space.shiftFolder(id: String, direction: Int): Space {
    if (direction != -1 && direction != 1) return this
    val folder = folders.find { it.id == id } ?: return this
    val siblings = folders.filter { it.parentId == folder.parentId && it.placement == folder.placement }
    val next = siblings.getOrNull(siblings.indexOf(folder) + direction) ?: return this
    val where = if (direction < 0) DropPosition.Before else DropPosition.After
    return moveFolder(id, next.id, where)
}

internal fun Space.liftFolder(id: String): Space {
    val parent = folders.find { it.id == id }?.parentId ?: return this
    return moveFolder(id, parent, DropPosition.After)
}

internal fun Space.moveFolder(id: String, destination: String, position: DropPosition = DropPosition.Inside): Space {
    if (id == destination) return this
    val index = folders.associateBy { it.id }
    val source = index[id] ?: return this
    val anchor = index[destination]
    val section = when (destination) {
        DROP_OPEN -> Placement.Open
        DROP_SAVED -> Placement.Saved
        else -> anchor?.placement ?: return this
    }
    if (section != source.placement) return this
    val parent = if (position == DropPosition.Inside) anchor?.id else anchor?.parentId
    if (index[parent]?.isGroup == true) return this
    // A subtree keeps its identity. Never hook it back onto itself or a descendant.
    var cursor = parent
    val visited = hashSetOf(id)
    while (cursor != null) {
        if (!visited.add(cursor)) return this
        cursor = (index[cursor] ?: return this).parentId
    }
    val rest = folders.filterNot { it.id == id }.toMutableList()
    val targetIndex = when {
        anchor == null || position == DropPosition.Inside -> rest.size
        else -> rest.indexOf(anchor) + if (position == DropPosition.After) 1 else 0
    }
    rest.add(targetIndex, source.copy(parentId = parent))
    return copy(folders = rest.map { if (it.id == parent) it.copy(expanded = true) else it })
}
