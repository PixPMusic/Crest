// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.Layout

/** Native Material controls for the adjacent-card bubbles. Swiping the main bar also changes
 * the focused card. The selected host stays legible when two sites have identical titles. */
@Composable
internal fun SplitControls(cards: List<Tab>, focused: String) {
    val model = browser
    val canAdd = model.space.tabs.filter { model.space.canSplit(focused, it.id) }
    var more by remember { mutableStateOf(false) }
    Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp).height(48.dp)
        .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.extraLarge)
        .horizontalScroll(rememberScrollState()).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        cards.forEachIndexed { index, card ->
            val selected = card.id == focused
            val host = Address.display(card.url)
            FilledIconToggleButton(checked = selected, onCheckedChange = { model.select(card.id) },
                modifier = Modifier.semantics { contentDescription = "Focus $host, ${index + 1} of ${cards.size}" },
                colors = IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = Color.Transparent, contentColor = secondary,
                    checkedContainerColor = activeColor, checkedContentColor = MaterialTheme.colorScheme.onPrimary)) {
                if (card.id in LocalFavicons.current || card.emoji != null) TabMark(card, 21.dp)
                else Text((index + 1).toString(), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (canAdd.isNotEmpty()) Box {
            Glyph(Icons.Rounded.Add, "Add to Split View", glyph = 20.dp) { more = true }
            DropdownMenu(more, onDismissRequest = { more = false }) {
                canAdd.distinctBy { it.splitId ?: it.id }.forEach { tab ->
                    DropdownMenuItem(text = { Text(Address.display(tab.url), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { TabMark(tab) }, onClick = {
                            more = false
                            model.joinSplit(focused, tab.id)
                        })
                }
            }
        }
        Glyph(Icons.Rounded.Close, "Separate tabs", glyph = 20.dp) {
            model.editSpace { it.separate(focused, all = true) }
        }
    }
}

@Composable
internal fun SplitPages(cards: List<Tab>, focused: String, spread: Boolean) {
    val model = browser
    val window = LocalWindowPlan.current
    val density = LocalDensity.current.density
    var origin by remember { mutableFloatStateOf(6f) }
    val members = cards.map { it.id }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow().x / density }) {
        val hinge = if (spread) window.crease?.let { it.copy(start = it.start - origin, end = it.end - origin) } else null
        val columns = window.wide && (window.layout != Layout.Book || spread)
        val measured = SplitPlan.measure(maxWidth.value, cards.size, columns, cards.map { it.splitWeight ?: 1f }, hinge)
        if (!measured.columns) {
            val active = cards.firstOrNull { it.id == focused } ?: cards.first()
            key(active.id) { WebContent(active, Modifier.fillMaxSize()) }
            return@BoxWithConstraints
        }
        var resize by remember(members, maxWidth, hinge) { mutableStateOf<List<Float>?>(null) }
        val sizes = resize ?: measured.widths
        val latest by rememberUpdatedState(sizes)
        val currentFocus by rememberUpdatedState(focused)
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxSize()) {
                cards.forEachIndexed { i, card ->
                    val selected = card.id == focused
                    val shape = RoundedCornerShape(14.dp)
                    val width = if (i == cards.lastIndex) Modifier.weight(1f) else Modifier.width(sizes[i].dp)
                    key(card.id) {
                        Box(width.fillMaxHeight().clip(shape)
                            .background(if (dark) Cinder else Paper)
                            .border(2.dp, if (selected) Sky else Color.Transparent, shape)) {
                            WebContent(card, Modifier.fillMaxSize())
                            if (!selected) Box(Modifier.fillMaxSize().semantics {
                                contentDescription = "Activate " + Address.display(card.url)
                            }.clickable(role = Role.Button) { model.select(card.id) })
                        }
                    }
                    if (i < cards.lastIndex) {
                        val divider = Modifier.width(measured.gaps[i].dp).fillMaxHeight()
                        if (measured.anchored) Spacer(divider)
                        else Box(divider.semantics {
                            contentDescription = "Column divider ${i + 1}"
                            val limit = sizes[i] + sizes[i + 1]
                            progressBarRangeInfo = ProgressBarRangeInfo(sizes[i] / limit, 0f..1f)
                            setProgress { fraction ->
                                model.editSpace { s -> s.resizeSplit(focused,
                                    SplitPlan.resize(sizes, i, fraction * limit - sizes[i])) }
                                true
                            }
                        }.pointerInput(members, i, this@BoxWithConstraints.maxWidth, density) {
                            detectHorizontalDragGestures(onDragEnd = {
                                resize?.let { final -> model.editSpace { it.resizeSplit(currentFocus, final) } }
                                resize = null
                            }, onDragCancel = { resize = null }) { change, amount ->
                                change.consume()
                                resize = SplitPlan.resize(resize ?: latest, i, amount / density)
                            }
                        }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(4.dp, 40.dp).background(Color.White.copy(.72f), CircleShape))
                        }
                    }
                }
            }
        }
    }
}
