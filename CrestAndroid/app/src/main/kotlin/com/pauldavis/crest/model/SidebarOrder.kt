// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** The same depth-first order drives the sidebar, keyboard navigation, toolbar
 * swipes and multi-tab actions. Collapsing a folder hides rows without renumbering tabs. */
internal sealed class BoardRow(val key: String) {
    data class SplitRow(val id: String, val members: List<Tab>, val style: SplitStyle, val depth: Int,
                        val hasVisibleMembers: Boolean) : BoardRow(id)
    data class TabRow(val tab: Tab, val depth: Int, val group: SplitRow? = null, val tail: Boolean = false) : BoardRow(tab.id)
    data class FolderRow(val folder: Folder, val depth: Int, val tabCount: Int) : BoardRow(folder.id)
    data object Divider : BoardRow("archive")
    data object New : BoardRow("new")
}

internal fun visibleRows(space: Space, includeHidden: Boolean = false): List<BoardRow> = buildList {
    val folders = space.folders.groupBy { it.parentId }
    val tabs = space.tabs.filter { it.kind != Kind.Start }.groupBy { it.folderId }
    // Count nested and collapsed content once, including every member of a split.
    val counts = mutableMapOf<String, Int>()
    fun count(id: String): Int {
        counts[id]?.let { return it }
        val total = tabs[id].orEmpty().size + folders[id].orEmpty().sumOf { count(it.id) }
        counts[id] = total
        return total
    }
    fun section(placement: Placement, parent: String?, depth: Int) {
        folders[parent]?.filter { it.placement == placement }?.forEach { f ->
            add(BoardRow.FolderRow(f, depth, count(f.id)))
            if (includeHidden || f.expanded) section(placement, f.id, depth + 1)
        }
        val local = tabs[parent]?.filter { it.placement == placement }.orEmpty()
        val splits = local.filter { it.splitId != null }.groupBy { it.splitId }
        local.forEach { tab ->
            val key = tab.splitId
            val cards = splits[key]
            if (key == null || cards == null || cards.size < 2) {
                add(BoardRow.TabRow(tab, depth))
            } else if (tab == cards.first()) {
                val style = space.splitStyles[key] ?: SplitStyle()
                val shown = cards.filter { includeHidden || !style.collapsed || it.id == space.selectedId }
                val heading = BoardRow.SplitRow(key, cards, style, depth, shown.isNotEmpty())
                add(heading)
                shown.forEach { add(BoardRow.TabRow(it, depth + 1, heading, it == shown.last())) }
            }
        }
    }
    section(Placement.Saved, null, 0)
    add(BoardRow.Divider)
    add(BoardRow.New)
    section(Placement.Open, null, 0)
}

internal val Space.orderedTabs: List<Tab>
    get() = buildList {
        addAll(tabs.filter { it.placement == Placement.Pinned && it.kind != Kind.Start })
        visibleRows(this@orderedTabs, includeHidden = true).forEach { row ->
            if (row is BoardRow.TabRow) add(row.tab)
        }
    }
