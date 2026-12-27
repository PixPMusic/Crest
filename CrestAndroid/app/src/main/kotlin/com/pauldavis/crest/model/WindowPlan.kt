// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Geometry in density-independent pixels. Reported hinges are positions in the activity window,
 * not half of the physical panel. A zero-width crease still needs a touch-safe gutter. */
data class Hinge(val vertical: Boolean, val start: Float, val end: Float, val separates: Boolean = true)
enum class Layout { Compact, Expanded, Book, Tabletop }

/** Center the entire panel in window coordinates and place its internal divider over the
 * measured crease. A flat, non-occluding fold still provides a useful alignment hint. */
data class SettingsFrame(val width: Float, val height: Float, val index: Float, val gutter: Float,
                         val stacked: Boolean)

data class SetupFrame(val stacked: Boolean, val steps: Float, val gutter: Float)

data class WindowPlan(val layout: Layout, val sidebar: Float = 0f, val gap: Float = 0f,
                      val right: Boolean = false, val crease: Hinge? = null,
                      val tabListWidth: Float = sidebar) {
    val wide get() = layout != Layout.Compact
    val separated get() = layout == Layout.Book || layout == Layout.Tabletop

    /** Flat windows trade width with the page. In a book, the hinge remains the page
     * boundary while the tab list can be pulled inward on its own panel. */
    fun resizeRange(width: Float) = if (layout == Layout.Book)
        minOf(264f, sidebar)..sidebar else sidebarRange(width)

    fun resizeBy(width: Float, current: Float, delta: Float): Float {
        if (!delta.isFinite() || layout !in listOf(Layout.Expanded, Layout.Book)) return current
        return (current + if (right) -delta else delta).coerceIn(resizeRange(width))
    }

    fun settingsFrame(width: Float, height: Float, insetX: Float = 0f, insetY: Float = 0f): SettingsFrame {
        // Android Photo Picker on the Fold uses the M3 sheet width and a three-quarter detent.
        val maxInset = if (crease?.vertical == true)
            minOf(crease.start, width - crease.end) - 248f else Float.MAX_VALUE
        val outerX = minOf((width - 640f) / 2f, maxInset).coerceAtLeast(insetX)
        val w = (width - 2 * outerX).coerceAtLeast(1f)
        val minHeight = if (crease?.vertical == false) height - crease.start + SETTINGS_HANDLE + 174f else 0f
        val h = minOf(maxOf(height * .75f, minHeight), height - insetY).coerceAtLeast(1f)
        if (crease != null) {
            val pad = if (crease.vertical) outerX else height - h + SETTINGS_HANDLE
            val size = if (crease.vertical) w else h - SETTINGS_HANDLE
            // List and detail each leave 9 dp inside their edge. Add 4 dp of clear
            // space on either side of a vertical hinge, close to the flat 27 dp gap.
            val clearance = if (crease.vertical) 4f else 10f
            val first = crease.start - pad - clearance
            val gap = crease.end - crease.start + 2f * clearance
            if (first >= 90f && size - first - gap >= 140f) {
                return SettingsFrame(w, h, first, gap, !crease.vertical)
            }
        }
        return SettingsFrame(w, h, (w * .4f).coerceIn(234f, 296f).coerceAtMost(w * .46f), 1f, false)
    }

    /** Wide setup pairs the editor with an unloaded preview. Respect the actual hinge on both
     * axes, including flat folds where WindowManager still reports the crease. */
    fun setupFrame(width: Float, height: Float): SetupFrame? {
        if (!wide) return null
        val fold = crease ?: return SetupFrame(false, (width / 3f).coerceIn(340f, 420f), 0f)
        val limit = if (fold.vertical) width else height
        if (fold.end > limit) return null
        return SetupFrame(!fold.vertical, fold.start - 8f, fold.end - fold.start + 16f)
    }

    fun contentScale(width: Float, height: Float): Float {
        if (wide || height < width || width < 402f) return 1f
        val headroom = ((600f - width) / 100f).coerceIn(0f, 1f)
        return 1f + ((width / 402f) - 1f).coerceIn(0f, .11f) * headroom
    }

    /** A separating panel has its own center for dialogs and full-height sheets. */
    fun offsetForModal(width: Float, onSidebar: Boolean): Float {
        if (layout != Layout.Book) return 0f
        val extent = if (onSidebar) width - sidebar else sidebar + gap
        return extent * (if (onSidebar == right) .5f else -.5f)
    }

    fun widthForModal(width: Float, onSidebar: Boolean): Float = when {
        layout != Layout.Book -> width
        onSidebar -> sidebar
        else -> width - sidebar - gap
    }

    companion object {
        const val SETTINGS_HANDLE = 16f
        const val SETTINGS_TITLE = 48f
        fun sidebarRange(width: Float) = 264f..minOf(width - 360f, 464f).coerceAtLeast(264f)

        fun measure(width: Float, height: Float, right: Boolean, hinge: Hinge?, preferred: Float? = null,
                    bookPreferred: Float? = null): WindowPlan {
            var crease: Hinge? = null
            if (hinge != null) {
                val boundary = if (hinge.vertical) width else height
                val first = hinge.start - 6f
                val last = boundary - hinge.end - 6f
                if (first >= 230 && last >= 230 && hinge.end >= hinge.start) {
                    crease = hinge
                    val gap = hinge.end - hinge.start + 12f
                    if (hinge.separates) {
                        if (!hinge.vertical) return WindowPlan(Layout.Tabletop, last, gap, crease = hinge)
                        val panel = if (right) last else first
                        val plan = WindowPlan(Layout.Book, panel, gap, right, hinge)
                        val preferredWidth = bookPreferred?.takeIf { it.isFinite() } ?: return plan
                        return plan.copy(tabListWidth = preferredWidth.coerceIn(plan.resizeRange(width)))
                    }
                }
            }
            if (width < 600f || height < 500f) return WindowPlan(Layout.Compact)
            val sidebar = preferred?.takeIf { it.isFinite() }?.coerceIn(sidebarRange(width))
                ?: (width * .36f).coerceIn(284f, 360f).coerceIn(sidebarRange(width))
            return WindowPlan(Layout.Expanded, sidebar, 0f, right, crease)
        }
    }
}
