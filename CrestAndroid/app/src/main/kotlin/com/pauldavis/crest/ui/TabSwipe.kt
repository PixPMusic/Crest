// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.TabNeighbors
import com.pauldavis.crest.model.TabSwipe
import com.pauldavis.crest.model.swipeNeighbors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** The gesture belongs to the bar. An adjacent page can reuse an already loaded WebView.
 * No speculative web loads, history entries or private page snapshots during a drag. */
@Stable
internal class TabMotion(val direction: Int, val animatePage: Boolean) {
    var progress by mutableFloatStateOf(0f)
    var neighbor by mutableStateOf<Tab?>(null)
    var settling: Job? = null

    fun reset() {
        settling?.cancel()
        settling = null
        progress = 0f
        neighbor = null
    }
}

@Composable
internal fun rememberTabMotion(tab: Tab, viewport: Dp, animatePage: Boolean): TabMotion {
    val model = browser
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val state = remember(tab.id, viewport, direction, animatePage) { TabMotion(direction, animatePage) }
    DisposableEffect(state, model.overlay, model.visiblePage, model.finding) {
        onDispose { state.reset() }
    }
    return state
}

@Composable
internal fun TabSwipeStage(state: TabMotion, active: Tab, background: Color,
                           content: @Composable (Tab, Boolean) -> Unit) {
    if (!state.animatePage) {
        Box(Modifier.fillMaxSize()) { content(active, false) }
        return
    }
    // Maintain the same keyed AndroidView host as the preview becomes the active page.
    // In particular, a cached desktop column needs to reflow to the cover's width.
    val slots = listOfNotNull(active, state.neighbor?.takeUnless { it.id == active.id })
    Box(Modifier.fillMaxSize().clipToBounds()) {
        for (slot in slots) key(slot.id) {
            val adjacent = slot.id != active.id
            val shift = Modifier.graphicsLayer {
                // At zero travel the outgoing preview may live for one final frame.
                // Keep it off-screen even when the finger just crossed the origin.
                val start = if (adjacent) { if (state.progress < 0f) -1f else 1f } else 0f
                translationX = (start - state.progress) * size.width * state.direction
            }
            Box(Modifier.fillMaxSize().then(shift).background(background)
                .then(if (adjacent) Modifier.clearAndSetSemantics { } else Modifier)) {
                content(slot, adjacent)
                if (adjacent) Box(Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                })
            }
        }
    }
}

@Composable
internal fun TabPlaceholder(tab: Tab, modifier: Modifier) {
    val look = browser.space.look
    Box(modifier.wear(look), contentAlignment = Alignment.Center) {
        Tone(look.isDark) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TabMark(tab, 40.dp)
                Text(tab.label, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Modifier.tabGestures(tab: Tab, state: TabMotion, reveal: () -> Unit): Modifier {
    val model = browser
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestReveal by rememberUpdatedState(reveal)
    val space = model.space
    val neighbors = remember(space.tabs, space.folders, tab.id) { space.swipeNeighbors(tab.id) }
    val latestTargets by rememberUpdatedState(neighbors)
    val reduceMotion = model.prefs.reduceMotion
    fun settle(step: Int, targets: TabNeighbors) {
        val target = targets[step]
        val end = if (target == null) 0f else step.toFloat()
        if (step != 0 && target == null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        state.settling?.cancel()
        state.settling = scope.launch {
            if (state.animatePage && !reduceMotion) {
                if (target != null) state.neighbor = target
                animate(state.progress, end, animationSpec = if (target == null)
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    else tween(205, easing = FastOutSlowInEasing)) { value, _ -> state.progress = value }
            }
            state.progress = 0f
            state.neighbor = null
            if (target != null && model.tab?.id == tab.id && model.space.id == space.id &&
                model.overlay == null && model.space.swipeNeighbors(tab.id)[step]?.id == target.id) model.select(target.id)
        }
    }
    return semantics {
        customActions = buildList {
            if (neighbors.previous != null) add(CustomAccessibilityAction("Previous tab") { settle(-1, neighbors); true })
            if (neighbors.next != null) add(CustomAccessibilityAction("Next tab") { settle(1, neighbors); true })
            add(CustomAccessibilityAction("Show tabs") { reveal(); true })
        }
    }.pointerInput(state, reduceMotion) {
        val velocity = VelocityTracker()
        var delta = Offset.Zero
        var horizontal: Boolean? = null
        var targets = latestTargets
        val threshold = 12.dp.toPx()
        // Only the actual bar's width matters in book posture, where the other
        // panel can already be displaying a second live page.
        fun pages(px: Float) = -px * state.direction / size.width.coerceAtLeast(1)
        detectDragGestures(
            onDragStart = {
                state.reset()
                velocity.resetTracking()
                delta = Offset.Zero
                horizontal = null
                targets = latestTargets
            },
            onDragCancel = { settle(0, targets) },
            onDragEnd = {
                when {
                    horizontal == true -> settle(TabSwipe.step(pages(delta.x), pages(velocity.calculateVelocity().x)), targets)
                    delta.y < -31.dp.toPx() && abs(delta.y) > abs(delta.x) -> latestReveal()
                    else -> state.reset()
                }
            }
        ) { change, amount ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            delta += amount
            if (horizontal == null && delta.getDistance() >= threshold) horizontal = TabSwipe.horizontal(delta.x, delta.y)
            if (horizontal == true && state.animatePage && !reduceMotion) {
                val raw = pages(delta.x)
                val next = targets[raw.sign.toInt()]
                state.neighbor = next
                state.progress = TabSwipe.travel(raw, next != null)
            }
        }
    }
}
