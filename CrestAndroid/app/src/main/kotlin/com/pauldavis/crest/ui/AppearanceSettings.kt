// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import kotlin.math.roundToInt

@Composable
fun AppearanceSettings(show: (Panel) -> Unit) {
    val model = browser
    val p = model.prefs
    var confirm by remember { mutableStateOf(false) }
    Group("Space icons") {
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
            listOf(false, true).forEach { dots ->
                val chosen = dots == p.spaceDots
                val shape = RoundedCornerShape(19.dp)
                Column(Modifier.clip(shape).semantics { selected = chosen }.clickable(role = Role.RadioButton) {
                    model.preferences { it.copy(spaceDots = dots) }
                }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(102.dp).border(if (chosen) 2.5.dp else 1.dp, if (chosen) activeColor else ink.copy(.12f), shape)
                        .padding(8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xff243039)).padding(6.dp)) {
                        Column {
                            listOf("LAUNCH NOTES","Decision log","Launch checklist").forEachIndexed { i, text ->
                                Row(Modifier.height(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(5.dp).background(listOf(Sky, Coral, Sage)[i], CircleShape))
                                    Text(text, fontSize = 4.sp, lineHeight = 6.sp, color = Color.White, modifier = Modifier.padding(start = 3.dp))
                                }
                            }
                        }
                        Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            templates.take(4).forEachIndexed { i, look ->
                                if (dots) Box(Modifier.size(5.dp).background(Color.White.copy(if (i == 0) 1f else .4f), CircleShape))
                                else SpaceMark(look, 10.dp)
                            }
                        }
                    }
                    Text(if (dots) "Dots" else "Icons", fontSize = 16.sp,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal, color = if (chosen) ink else secondary)
                }
            }
        }
    }
    Group("Window") {
        WindowSample()
        Line()
        Choice("Wide layout", p.windowPreset.label, WindowPreset.entries.map { it.label }) { label ->
            model.preferences { it.copy(windowPreset = WindowPreset.entries.first { preset -> preset.label == label }) }
        }
        Line()
        Toggle("Sidebar on right", p.sidebarRight) { value -> model.preferences { it.copy(sidebarRight = value) } }
        Line()
        Toggle("Follow Space accent", p.followAccent) { value -> model.preferences { it.copy(followAccent = value) } }
        Line()
        Choice("Appearance", p.appearance.name, Appearance.entries.map { it.name }) { value ->
            model.preferences { it.copy(appearance = Appearance.valueOf(value)) }
        }
        Line()
        Toggle("Reduce motion", p.reduceMotion) { value -> model.preferences { it.copy(reduceMotion = value) } }
    }
    var editing by remember { mutableStateOf(false) }
    if (editing) CompactBarEditor { editing = false }
    Group("Address bar") {
        Option("Customize Toolbar", Icons.Outlined.Tune, value = p.compactBar.title, chevron = true) { editing = true }
        Line()
        Choice("Compact position", if (p.addressTop) "Top" else "Bottom", listOf("Top", "Bottom")) { value ->
            model.preferences { it.copy(addressTop = value == "Top") }
        }
        Line()
        Toggle("Show full address", p.fullAddress) { value -> model.preferences { it.copy(fullAddress = value) } }
        Line()
        Toggle("Hide toolbar on scroll", p.hideOnScroll) { value -> model.preferences { it.copy(hideOnScroll = value) } }
    }
    Group("Tabs and pins") {
        Toggle("Compact tabs", p.compactTabs) { value -> model.preferences { it.copy(compactTabs = value) } }
        Line()
        Toggle("Show close buttons", p.showClose) { value -> model.preferences { it.copy(showClose = value) } }
        Line()
        Toggle("Show tab count", p.showCount) { value -> model.preferences { it.copy(showCount = value) } }
        Line()
        Choice("Pins per row", p.pinColumns.toString(), (2..6).map(Int::toString)) { value ->
            model.preferences { it.copy(pinColumns = value.toInt()) }
        }
        Line()
        Option("More Customization", chevron = true) { show(Panel.Details) }
    }
    Group("Page") {
        Choice("Default text zoom", "${p.textZoom}%", listOf(75,85,90,100,110,120,125,150,175,200).map { "$it%" }) { value ->
            model.preferences { it.copy(textZoom = value.trimEnd('%').toInt()) }
        }
    }
    Group { Option("Reset Appearance", color = actionColor) { confirm = true } }
    if (confirm) Confirm("Reset Appearance?", "Restore the default layout and colors. Your Spaces will keep their themes.",
        "Reset", { confirm = false }) {
        model.preferences { it.resetAppearance() }
        confirm = false
    }
}

@Composable
private fun WindowSample() {
    val model = browser
    val p = model.prefs
    val look = model.space.look
    val fg = look.foreground
    val preset = p.windowPreset
    @Composable
    fun address() {
        Box(Modifier.fillMaxWidth().height(22.dp).background(fg.copy(.09f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center) {
            Text("example.com", fontSize = 9.sp, color = fg, lineHeight = 10.sp)
        }
    }
    @Composable
    fun RowScope.samplePage() {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (!preset.addressInSidebar && preset != WindowPreset.BottomBar) address()
            if (preset == WindowPreset.TabStrip) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (title in listOf("Reading list", "Meeting notes", "Weekend plans")) {
                        Text(title, Modifier.weight(1f).background(fg.copy(.13f), RoundedCornerShape(5.dp)).padding(4.dp),
                            color = fg, fontSize = 8.sp, maxLines = 1, lineHeight = 10.sp, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().background(if (dark) Cinder else Paper, RoundedCornerShape(12.dp))
                .padding(6.dp)) {
                Text("Sample page", fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold)
                Text("A little room to read", fontSize = 7.sp, lineHeight = 11.sp)
                Text("Text and images with your chosen settings", fontSize = 6.sp, lineHeight = 10.sp)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(12.dp)
                    .background((if (p.followAccent) look.accentColor else Blue).copy(.22f), RoundedCornerShape(3.dp)))
            }
            if (preset == WindowPreset.BottomBar) address()
        }
    }
    Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp).fillMaxWidth().height(286.dp)
        .clip(RoundedCornerShape(16.dp)).wear(look).background(Color.Black.copy(if (look.isDark) .25f else .03f))
        .padding(5.dp).clearAndSetSemantics { contentDescription = "Preview of the expanded window layout" },
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (p.sidebarRight) samplePage()
        if (preset == WindowPreset.Icons) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(6) {
                    Box(Modifier.size(23.dp).background(fg.copy(.09f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Language, null, Modifier.size(12.dp), tint = fg) }
                }
            }
        } else if (preset != WindowPreset.TabStrip) Column(Modifier.weight(.68f).fillMaxHeight()) {
            if (preset.addressInSidebar) address()
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(p.pinColumns) {
                    Box(Modifier.weight(1f).height(24.dp).background(fg.copy(.1f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Language, null, Modifier.size(11.dp), tint = fg) }
                }
            }
            listOf("Example folder", "Reading list", "Weekend plans", "Recipes", "New Tab",
                "Meeting notes", "Flight tickets", "Split View", "Draft", "Research").forEachIndexed { i, title ->
                if (preset == WindowPreset.Cards && i > 4) {
                    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(52.dp)
                        .background(fg.copy(.09f), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Language, null, Modifier.size(18.dp), tint = fg)
                    }
                }
                val highlighted = i == 5
                val color = if (highlighted) Ink else fg
                Row(Modifier.fillMaxWidth().height(if (p.compactTabs) 18.dp else 21.dp)
                    .background(if (highlighted) p.customHighlight?.let(::rgb) ?: Paper.copy(.85f) else Color.Transparent,
                        RoundedCornerShape(6.dp)).padding(start = if (i in listOf(1,2,8,9)) 13.dp else 5.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(when (i) {
                        0 -> Icons.Outlined.FolderOpen
                        4 -> Icons.Rounded.Add
                        7 -> Icons.Outlined.ViewWeek
                        else -> Icons.Outlined.Language
                    }, null, Modifier.size(11.dp), tint = color)
                    Text(title, fontSize = 8.sp, lineHeight = 10.sp, maxLines = 1, color = color,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    if (p.showClose && i > 4) Icon(Icons.Rounded.Close, null, Modifier.size(9.dp), tint = color)
                }
            }
        }
        if (!p.sidebarRight) samplePage()
    }
}

@Composable
fun DetailSettings() {
    val model = browser
    val p = model.prefs
    WindowSample()
    Group("Selected tab") {
        val options = listOf(null, 0xfbf5e6, 0x8dbf9a, 0x62a9d8, 0xf2c14e, 0xe9604b, 0x172238)
        TileGrid(options, 4, gap = 4.dp) { color ->
            val selected = p.customHighlight == color
            Box(Modifier.padding(8.dp).size(46.dp).border(if (selected) 3.dp else 1.dp,
                if (selected) activeColor else ink.copy(.24f), CircleShape).padding(4.dp)
                .background(color?.let(::rgb) ?: formColor, CircleShape).clip(CircleShape)
                .semantics { this.selected = selected; contentDescription = color?.let { "Color #%06x".format(it) } ?: "Automatic" }
                .clickable { model.preferences { it.copy(customHighlight = color) } }, contentAlignment = Alignment.Center) {
                if (color == null) Icon(Icons.Outlined.AutoAwesome, null)
            }
        }
    }
    Group("Sidebar") {
        Option("Space icon background", value = "${(p.sidebarOpacity * 100).roundToInt()}%")
        Slider(p.sidebarOpacity, { value -> model.preferences { it.copy(sidebarOpacity = value) } },
            valueRange = 0f..0.5f, modifier = Modifier.padding(horizontal = 16.dp))
    }
}

private data class BarDraft(val controls: BarControls, val top: Boolean)

/** A drag and all its intermediate positions count as one change. Only Done writes preferences. */
@Composable
internal fun CompactBarEditor(close: () -> Unit) {
    val model = browser
    var draft by remember { mutableStateOf(BarDraft(model.prefs.compactBar.settled(), model.prefs.addressTop)) }
    var drag by remember { mutableStateOf<BarControls?>(null) }
    val undo = remember { mutableStateListOf<BarDraft>() }
    val redo = remember { mutableStateListOf<BarDraft>() }
    val controls = drag ?: draft.controls
    fun change(next: BarDraft) {
        if (draft == next) return
        undo.add(draft)
        redo.clear()
        draft = next
    }
    fun arrange(next: BarControls) = change(draft.copy(controls = next))

    Sheet(close) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(Icons.Rounded.Close, "Cancel", click = close)
            Spacer(Modifier.weight(1f))
            Glyph(Icons.AutoMirrored.Rounded.Undo, "Undo", enabled = undo.isNotEmpty()) {
                redo.add(draft)
                draft = undo.removeAt(undo.lastIndex)
            }
            Glyph(Icons.AutoMirrored.Rounded.Redo, "Redo", enabled = redo.isNotEmpty()) {
                undo.add(draft)
                draft = redo.removeAt(redo.lastIndex)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                model.preferences { it.copy(addressTop = draft.top, compactBar = draft.controls) }
                close()
            }) { Text("Done") }
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Customize Toolbar", 23)
            Group("Compact layout") {
                Choice("Preset", controls.title, BarPreset.entries.map { it.label }) { label ->
                    arrange(BarPreset.entries.first { it.label == label }.controls)
                }
                Line()
                Choice("Position", if (draft.top) "Top" else "Bottom", listOf("Top", "Bottom")) { label ->
                    change(draft.copy(top = label == "Top"))
                }
            }
            Group("Toolbar", footer = "Drag a handle or use the arrows to change the order. Extra controls appear in More.") {
                controls.row.forEachIndexed { index, piece ->
                    key(piece) {
                        if (index > 0) Line()
                        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp).pointerInput(piece) {
                                var distance = 0f
                                detectDragGestures(
                                    onDragStart = { distance = 0f },
                                    onDragCancel = { drag = null },
                                    onDragEnd = { drag?.let(::arrange); drag = null },
                                ) { event, amount ->
                                    event.consume()
                                    distance += amount.y
                                    val origin = draft.controls.row.indexOf(piece)
                                    drag = draft.controls.insert(piece, origin + (distance / 52.dp.toPx()).roundToInt())
                                }
                            }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragIndicator, null, tint = secondary) }
                            Text(piece.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Glyph(Icons.Rounded.ArrowUpward, "Move ${piece.label} up", enabled = index > 0) {
                                arrange(controls.insert(piece, index - 1))
                            }
                            Glyph(Icons.Rounded.ArrowDownward, "Move ${piece.label} down", enabled = index < controls.row.lastIndex) {
                                arrange(controls.insert(piece, index + 1))
                            }
                            if (piece == BarPiece.Address) Spacer(Modifier.width(48.dp))
                            else Glyph(Icons.Rounded.RemoveCircleOutline, "Remove ${piece.label}", tint = MaterialTheme.colorScheme.error) {
                                arrange(controls.without(piece))
                            }
                        }
                    }
                }
            }
            Group("Inside the address") {
                val options = listOf("None") + (BarPiece.entries - BarPiece.Address).map { it.label }
                Choice("Leading", controls.lead?.label ?: "None", options) { label ->
                    arrange(controls.atEnd(BarPiece.entries.firstOrNull { it.label == label }, leading = true))
                }
                Line()
                Choice("Trailing", controls.trail?.label ?: "None", options) { label ->
                    arrange(controls.atEnd(BarPiece.entries.firstOrNull { it.label == label }, leading = false))
                }
            }
            val available = BarPiece.entries - controls.pieces.toSet()
            if (available.isNotEmpty()) Group("Add controls") {
                available.forEachIndexed { index, piece ->
                    if (index > 0) Line()
                    Option(piece.label, piece.icon, trailing = { Icon(Icons.Rounded.Add, null, tint = activeColor) }) {
                        val tabs = controls.row.indexOf(BarPiece.Tabs)
                        val end = if (tabs > controls.row.indexOf(BarPiece.Address)) tabs else controls.row.size
                        arrange(controls.insert(piece, end))
                    }
                }
            }
        }
    }
}
