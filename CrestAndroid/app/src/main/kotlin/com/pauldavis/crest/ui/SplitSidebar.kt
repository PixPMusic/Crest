// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Tab

@Composable
internal fun splitSurface(style: SplitStyle): Color =
    style.tint?.let { rgb(it).copy(.24f) } ?: ink.copy(.085f)

@Composable
internal fun SplitHeader(row: BoardRow.SplitRow, space: Space, modifier: Modifier = Modifier,
                         bounds: SidebarDrag? = null) {
    val model = browser
    val style = row.style
    val shape = if (row.hasVisibleMembers) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        else RoundedCornerShape(16.dp)
    val active = row.members.any { it.id == space.selectedId }
    val menu = { model.overlay = Overlay.SplitActions(row.id) }
    val gesture = if (bounds == null) Modifier else {
        Modifier.holdRow(row.id, bounds, onDrop = { target ->
            model.editSpace(space.id) { it.drop(row.id, target) }
        }, menu = menu)
    }
    Row(modifier.fillMaxWidth().padding(start = (row.depth * 18).dp, top = 3.dp)
        .then(gesture).clip(shape).background(splitSurface(style)),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(48.dp).semantics {
            heading()
            stateDescription = if (style.collapsed) "Collapsed" else "Expanded"
            selected = active
        }.clickable(role = Role.Button) {
            model.editSpace(space.id) { it.styleSplit(row.id) { old -> old.copy(collapsed = !old.collapsed) } }
        }.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                when {
                    style.collapsed -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                    style.emoji != null -> Text(style.emoji, maxLines = 1)
                    else -> SplitIcons(row.members, space.selectedId)
                }
            }
            Text(style.label, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
            Text(row.members.size.toString(), color = secondary, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clearAndSetSemantics { })
        }
        if (bounds != null) Glyph(Icons.Rounded.MoreHoriz, "Split View actions", click = menu)
        else model.selection?.let { selection ->
            val ids = row.members.mapTo(hashSetOf()) { it.id }
            Checkbox(checked = selection.containsAll(ids), modifier = Modifier.semantics {
                contentDescription = "Select split tabs"
            }, onCheckedChange = { model.toggleSelection(ids) })
        }
    }
}

@Composable
private fun SplitIcons(cards: List<Tab>, focused: String?) {
    val order = cards.sortedBy { it.id == focused }.takeLast(3)
    val duration = if (browser.prefs.reduceMotion) 0 else 180
    Box(Modifier.size(30.dp, 24.dp).clearAndSetSemantics { }, contentAlignment = Alignment.CenterStart) {
        order.forEachIndexed { i, tab ->
            key(tab.id) {
                val layer = order.lastIndex - i
                val dx by animateFloatAsState(i * 5f, tween(duration), label = "Split icon order")
                val dy by animateFloatAsState(if (tab.id == focused) -1f else 0f, tween(duration), label = "Focused card")
                Box(Modifier.offset { IntOffset(dx.dp.roundToPx(), dy.dp.roundToPx()) }.size(20.dp).rotate(-3.5f * layer).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(Dp.Hairline, ink.copy(.22f), CircleShape),
                    contentAlignment = Alignment.Center) { TabMark(tab, 16.dp) }
            }
        }
    }
}

@Composable
internal fun SplitMenu(group: String) {
    val model = browser
    val cards = model.space.tabs.filter { it.splitId == group }
    if (cards.isEmpty()) { LaunchedEffect(group) { model.dismiss() }; return }
    val style = model.space.splitStyles[group] ?: SplitStyle()
    var prompt by remember { mutableStateOf("") }
    fun change(edit: (SplitStyle) -> SplitStyle) {
        model.editSpace { it.styleSplit(group, edit) }
        model.dismiss()
    }
    MenuSheet(style.label, model::dismiss) {
        Group {
            Option("Rename Split View…", Icons.Outlined.Edit) { prompt = "Rename Split View" }
            Option("Change Icon…", Icons.Outlined.EmojiEmotions) { prompt = "Change Icon" }
            if (style.emoji != null) Option("Use Stacked Icons", Icons.Outlined.Layers) { change { it.copy(emoji = null) } }
            Option(if (style.collapsed) "Expand Split View" else "Collapse Split View", Icons.Rounded.UnfoldMore) {
                change { it.copy(collapsed = !it.collapsed) }
            }
        }
        Group("Color") {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                val colors = listOf("Default" to null, "Blue" to Blue, "Sky" to Sky, "Yellow" to Butter,
                    "Green" to Sage, "Coral" to Coral, "Purple" to Color(0xff9959ca))
                colors.forEach { (name, color) ->
                    val value = color?.toArgb()?.and(0xffffff)
                    Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                        .semantics { contentDescription = name; selected = style.tint == value }
                        .clickable { change { it.copy(tint = value) } }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(30.dp).background(color ?: ink.copy(.12f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (style.tint == value) Icon(Icons.Rounded.Check, null, Modifier.size(19.dp),
                                tint = if (color == null) ink else if (color.luminance() < .3f) Color.White else Ink)
                        }
                    }
                }
            }
        }
        Group {
            Option("Separate All Tabs", Icons.Outlined.ViewStream) {
                model.editSpace { it.separate(cards.first().id, all = true) }
                model.dismiss()
            }
            if (cards.all { it.placement == Placement.Open }) Option("Close Split", Icons.Rounded.Close,
                color = MaterialTheme.colorScheme.error) { model.closeSplit(group) }
        }
    }
    if (prompt.isNotEmpty()) {
        val rename = prompt == "Rename Split View"
        Prompt(prompt, if (rename) style.label else style.emoji.orEmpty(),
            if (rename) "Split View Name" else "Emoji", { prompt = "" }) { text ->
            if (rename) change { it.copy(title = text) } else change { it.copy(emoji = text.take(6)) }
        }
    }
}
