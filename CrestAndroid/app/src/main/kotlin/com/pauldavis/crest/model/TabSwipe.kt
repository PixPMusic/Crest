// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import kotlin.math.abs
import kotlin.math.sign

/** Resolve neighbors just as CrestCore's SidebarOutline.Swipe does. Swipe through a
 * split one card at a time, skip closed folders and stop at the ends of this Space. */
internal data class TabNeighbors(val previous: Tab?, val next: Tab?) {
    operator fun get(direction: Int) = when (direction) {
        -1 -> previous
        1 -> next
        else -> null
    }
}

internal fun Space.swipeNeighbors(id: String): TabNeighbors {
    val order = orderedTabs
    val index = order.indexOfFirst { it.id == id }
    val openFolders = if (folders.all { it.expanded }) null else visibleRows(this).mapNotNullTo(hashSetOf()) { row ->
        (row as? BoardRow.FolderRow)?.folder?.takeIf { it.expanded }?.id
    }
    fun visible(tab: Tab) = openFolders == null || tab.folderId == null || tab.folderId in openFolders
    val before = (index - 1 downTo 0).firstNotNullOfOrNull { order[it].takeIf(::visible) }
    val after = (index + 1 until order.size).firstNotNullOfOrNull { order[it].takeIf(::visible) }
    return TabNeighbors(before, after)
}

/** Fractions are positive toward the next tab, in units of the actual page width. */
internal object TabSwipe {
    const val DOMINANCE = 1.35f
    const val LANDING = .50f
    const val BOUNDARY = .12f

    fun horizontal(dx: Float, dy: Float) = abs(dx) >= abs(dy) * DOMINANCE

    fun travel(raw: Float, available: Boolean): Float = when {
        !raw.isFinite() -> 0f
        available -> raw.coerceIn(-1f, 1f)
        else -> raw.sign * BOUNDARY * (1f - 1f / (abs(raw) * 3f + 1f))
    }

    /** A quick flick can carry a short pull over the threshold. A reversal can cancel
     * a swipe but never select a tab on the side the person did not pull into view. */
    fun step(raw: Float, velocity: Float): Int {
        if (!raw.isFinite() || !velocity.isFinite()) return 0
        val predicted = raw + velocity * .16f
        return if (abs(predicted) >= LANDING && predicted.sign == raw.sign) raw.sign.toInt() else 0
    }
}
