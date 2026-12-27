// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.pauldavis.crest.model.*

@Stable
internal class SidebarDrag(private val workspace: () -> Space) {
    val bounds = mutableMapOf<String, Rect>()
    var source by mutableStateOf<String?>(null)
    var hover by mutableStateOf<String?>(null)
    var position by mutableStateOf(DropPosition.Inside)
        private set
    val moving get() = source != null

    private var checked: Pair<String?, DropPosition>? = null

    fun move(key: String, location: Offset) {
        source = key
        // Pin tiles can be inside a larger drop area. Prefer the individual tile.
        val target = bounds.entries.asSequence().filter { (id, rect) -> id != key && rect.contains(location) }
            .minByOrNull { (_, rect) -> rect.width * rect.height }
        val space = workspace()
        val folder = space.folders.firstOrNull { it.id == key }
        val dest = target?.key
        position = if (folder == null || target == null || dest == DROP_OPEN || dest == DROP_SAVED)
            DropPosition.Inside else {
            val row = target.value
            val fraction = (location.y - row.top) / row.height
            when {
                fraction < .25f -> DropPosition.Before
                fraction > .75f -> DropPosition.After
                else -> DropPosition.Inside
            }
        }
        val candidate = dest to position
        if (candidate == checked) return
        checked = candidate
        val invalid = when {
            dest == null -> true
            folder != null -> space.moveFolder(key, dest, position) == space
            space.tab(key) == null -> space.drop(key, dest) == space
            space.tabs.any { it.splitId == dest } ->
                space.tab(key)?.kind != Kind.Web || space.tab(key)?.splitId == dest || space.tabs.count { it.splitId == dest } >= 4
            else -> false
        }
        hover = if (invalid) null else dest
    }

    fun finish() { source = null; hover = null; checked = null; position = DropPosition.Inside }
}

@Composable
internal fun Modifier.dropTarget(drag: SidebarDrag, key: String): Modifier {
    DisposableEffect(key, drag) { onDispose { drag.bounds.remove(key) } }
    val color = ink.copy(.88f)
    val hover = when {
        drag.hover != key -> Modifier
        drag.position == DropPosition.Inside -> Modifier.border(2.dp, color, RoundedCornerShape(13.dp))
        else -> Modifier.drawWithContent {
            drawContent()
            val y = if (drag.position == DropPosition.Before) 0f else size.height
            drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 3.dp.toPx())
        }
    }
    return onGloballyPositioned { drag.bounds[key] = it.boundsInRoot() }.then(hover)
}

@Composable
internal fun DropZone(drag: SidebarDrag, key: String, height: Dp, title: String, show: Boolean = true) {
    Box(Modifier.fillMaxWidth().height(height).then(if (show) Modifier.dropTarget(drag, key) else Modifier),
        contentAlignment = Alignment.Center) {
        if (show && drag.moving) {
            Box(Modifier.fillMaxSize().padding(vertical = 3.dp).background(ink.copy(.09f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center) { Text(title, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** Holding a row opens the menu on release. Once the finger moves, drag it over
 * another tab, a folder, a section or the pin tray. Never turn a cancelled drop into a click. */
@Composable
internal fun Modifier.holdRow(key: String, targets: SidebarDrag, onLift: (Boolean) -> Unit = {},
                              onDrop: (String) -> Unit, menu: () -> Unit): Modifier {
    var offset by remember(key) { mutableStateOf(Offset.Zero) }
    var lifted by remember(key) { mutableStateOf(false) }
    val currentMenu by rememberUpdatedState(menu)
    val currentDrop by rememberUpdatedState(onDrop)
    val haptics = LocalHapticFeedback.current
    return dropTarget(targets, key).zIndex(if (lifted) 1f else 0f)
        .semantics { onLongClick { menu(); true } }
        .pointerInput(key, targets) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                lifted = true
                onLift(true)
                val origin = (targets.bounds[key]?.topLeft ?: Offset.Zero) + down.position
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes
                            .firstOrNull { it.id == held.id } ?: break
                        offset += change.positionChange()
                        change.consume()
                        if (targets.moving || offset.getDistance() > 10.dp.toPx()) targets.move(key, origin + offset)
                        if (!change.pressed) {
                            if (!targets.moving) currentMenu() else targets.hover?.let(currentDrop)
                            break
                        }
                    }
                } finally {
                    targets.finish()
                    lifted = false
                    onLift(false)
                    offset = Offset.Zero
                }
            }
        }.graphicsLayer {
            translationX = offset.x
            translationY = offset.y
            scaleX = if (lifted) .97f else 1f
            scaleY = scaleX
        }
}
