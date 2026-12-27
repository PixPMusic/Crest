// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Horizontal geometry in dp. A compact host shows a single focused page. On a book fold,
 * put the extra member of an odd-size group on the first panel, just as in CrestMobile.
 * No resize gesture can move a page across a separating hinge. */
data class SplitPlan(val widths: List<Float>, val gaps: List<Float>, val anchored: Boolean) {
    val columns get() = widths.size > 1

    companion object {
        const val DIVIDER = 14f
        const val MIN_WIDTH = 166f
        fun measure(width: Float, count: Int, wide: Boolean, weights: List<Float> = emptyList(), hinge: Hinge? = null): SplitPlan {
            val single = SplitPlan(listOf(width.coerceAtLeast(0f)), emptyList(), false)
            if (!wide || count !in 2..4) return single
            val gaps = MutableList(count - 1) { DIVIDER }
            if (hinge != null && hinge.vertical && hinge.separates) {
                val leftCount = (count + 1) / 2
                val rightCount = count - leftCount
                val left = (hinge.start - 7f - (leftCount - 1) * DIVIDER) / leftCount
                val right = (width - hinge.end - 7f - (rightCount - 1) * DIVIDER) / rightCount
                if (minOf(left, right) < 112f) return single
                gaps[leftCount - 1] = hinge.end - hinge.start + 14f
                return SplitPlan(List(leftCount) { left } + List(rightCount) { right }, gaps, true)
            }
            val available = width - gaps.sum()
            if (available < count * MIN_WIDTH) return single
            val total = weights.sum()
            val sizes = if (weights.size != count || total <= 0 || !total.isFinite() || weights.any { it <= 0 })
                List(count) { available / count }
            else {
                val proposed = weights.map { it / total * available }
                // Preserve valid user sizes. When space shrinks, share the excess proportionally
                // between columns that still have room above the minimum.
                val surplus = proposed.sumOf { (it - MIN_WIDTH).coerceAtLeast(0f).toDouble() }.toFloat()
                if (surplus <= 0f) List(count) { available / count }
                else proposed.map { MIN_WIDTH + (it - MIN_WIDTH).coerceAtLeast(0f) / surplus * (available - count * MIN_WIDTH) }
            }
            return SplitPlan(sizes, gaps, false)
        }

        fun resize(sizes: List<Float>, edge: Int, delta: Float): List<Float> {
            if (edge !in 0 until sizes.lastIndex || !delta.isFinite()) return sizes
            val move = delta.coerceIn((MIN_WIDTH - sizes[edge]).coerceAtMost(0f), (sizes[edge + 1] - MIN_WIDTH).coerceAtLeast(0f))
            return sizes.mapIndexed { i, size -> when (i) { edge -> size + move; edge + 1 -> size - move; else -> size } }
        }
    }
}
