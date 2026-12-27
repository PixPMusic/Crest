// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.*
import kotlin.math.roundToInt

/** Shared by first run, the Space menu and Settings. Each edit immediately updates the live colors. */
@Composable
fun SpaceEditor(space: Space, title: String? = null, customization: Boolean = false, preview: (() -> Unit)? = null) {
    val model = browser
    val look = space.look
    fun look(next: Look) = model.editSpace(space.id) { it.copy(look = next) }
    var colorWell by rememberSaveable(space.id) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
        if (preview != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(start = 6.dp).size(76.dp), contentAlignment = Alignment.Center) { SpaceMark(look, 53.dp) }
                Spacer(Modifier.weight(1f))
                Pill("Preview", primary = false, icon = Icons.Rounded.Visibility, click = preview)
            }
        }
        if (customization) {
            var previous by remember(space.id) { mutableStateOf<Look?>(null) }
            Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(275.dp).clip(RoundedCornerShape(18.dp)).wear(look)
                .background(Color.Black.copy(if (look.isDark) .34f else .04f)).padding(14.dp)) {
                Tone(look.isDark) {
                    Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ previous = look; look(templates.filterNot { it == look }.random()) },
                            colors = ButtonDefaults.textButtonColors(containerColor = ink.copy(.12f), contentColor = ink)) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(17.dp))
                            Text(" Shuffle")
                        }
                        TextButton({ previous?.let { look(it) }; previous = null }, enabled = previous != null,
                            colors = ButtonDefaults.textButtonColors(containerColor = ink.copy(.12f), contentColor = ink)) {
                            Text("Undo")
                        }
                    }
                    SpaceMark(look, 146.dp, Modifier.align(Alignment.Center))
                    Row(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        InlineField(space.name, "Name", Modifier.weight(1f)) { name ->
                            model.editSpace(space.id) { it.copy(name = name.take(100)) }
                        }
                        Icon(Icons.Rounded.Edit, null, Modifier.size(19.dp), tint = secondary)
                    }
                }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading(title ?: space.label, 22, Modifier.padding(start = 20.dp))
            Group {
                InlineField(space.name, "Name") { name -> model.editSpace(space.id) { it.copy(name = name.take(100)) } }
            }
        }
        Group("Templates", "A template sets the icon and colors together.") {
            BoxWithConstraints(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                val columns = if (maxWidth < 408.dp) 3 else ((maxWidth.value + 8) / 88).toInt().coerceIn(3, 6)
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    listOf("Simple" to templates.take(6), "Heraldic" to templates.drop(6)).forEach { (name, items) ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caps(name)
                            TileGrid(items, columns) { template ->
                                SelectableTile(template.name, look == template, { look(template) }) {
                                    Box(Modifier.size(64.dp, 58.dp).clip(RoundedCornerShape(8.dp)).wear(template)
                                        .border(.6.dp, ink.copy(alpha = .20f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center) { SpaceMark(template, 30.dp) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Group("Colors") {
            listOf("Background" to look.colors, "Accent" to listOf(look.accent), "Pattern" to listOf(look.field))
                .forEachIndexed { index, (name, colors) ->
                    if (index > 0) Line()
                    Option(name, trailing = {
                        val c = colors.map(::rgb)
                        Box(Modifier.size(60.dp, 34.dp).clip(CircleShape)
                            .background(Brush.linearGradient(if (c.size == 1) c + c else c))
                            .border(1.dp, ink.copy(.18f), CircleShape))
                    }) { colorWell = name }
                }
            Line()
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Caps("Presets")
                TileGrid(palettes, 4, gap = 6.dp) { palette ->
                    SelectableTile(palette.name, palette.colors == look.colors && palette.accent == look.accent,
                        { look(look.withPalette(palette)) }, compact = true) {
                        Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(7.dp))
                            .background(Brush.linearGradient(palette.colors.map(::rgb))).padding(6.dp),
                            contentAlignment = Alignment.CenterStart) {
                            Box(Modifier.size(14.dp).background(rgb(palette.accent), CircleShape))
                        }
                    }
                }
            }
        }
        Group("Icon") { SymbolPicker(look, ::look) }
        Group("Background") {
            Choice("Pattern", look.pattern, listOf("Solid", "Stripes", "Dots", "Rings")) { look(look.copy(pattern = it)) }
            Line()
            Choice("Text color", look.text, listOf("Automatic", "Light", "Dark")) { look(look.copy(text = it)) }
            Line()
            ValueSlider("Texture", look.texture) { look(look.copy(texture = it)) }
            ValueSlider("Intensity", look.intensity, .20f..1f) { look(look.copy(intensity = it)) }
        }
        TextButton(onClick = { look(templates.first()) }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Reset Appearance")
        }
    }
    colorWell?.let { role ->
        ColorWell(role, look, close = { colorWell = null }) { next -> look(next) }
    }
}

@Composable
private fun SelectableTile(title: String, chosen: Boolean, choose: () -> Unit, compact: Boolean = false,
                           image: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(if (chosen) activeColor.copy(alpha = .14f) else ink.copy(alpha = .045f))
        .border(if (chosen) 2.dp else .65.dp, if (chosen) activeColor else ink.copy(.15f), shape)
        .semantics { selected = chosen }.clickable(role = Role.Button, onClick = choose).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        image()
        Text(title, Modifier.heightIn(min = if (compact) 14.dp else 30.dp), fontSize = if (compact) 11.sp else 12.sp,
            lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun ValueSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0,
                label: String = "${(value * 100).roundToInt()}%", change: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            Text(label, fontSize = 14.sp, color = secondary)
        }
        Slider(value.coerceIn(range), change, valueRange = range, steps = steps, modifier = Modifier.semantics {
            contentDescription = title
        })
    }
}

@Composable
private fun SymbolPicker(look: Look, update: (Look) -> Unit) {
    var type by rememberSaveable(look.name) { mutableStateOf(when (look.symbol) {
        in charges -> "Crest"
        in materialSymbols -> "Symbol"
        else -> "Emoji"
    }) }
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Segments(listOf("Crest", "Symbol", "Emoji"), type, { it }) { type = it }
        if (type == "Emoji") {
            InlineField(if (look.symbol in charges || look.symbol in materialSymbols) "" else look.symbol, "Enter emoji") {
                update(look.copy(symbol = it.take(12)))
            }
        }
        val options = when (type) {
            "Crest" -> charges.keys.toList()
            "Symbol" -> materialSymbols.keys.toList()
            else -> listOf("🌊", "🐙", "🏡", "🚀", "🎧", "🦋", "🐳", "💻", "🧭", "🌿", "🏕️", "🥑", "❤️", "🌙", "🏔️")
        }
        TileGrid(options, 5) { name ->
            val changed = look.copy(symbol = name)
            Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                .background(if (look.symbol == name) activeColor.copy(.22f) else ink.copy(.05f))
                .semantics { contentDescription = name; selected = look.symbol == name }
                .clickable { update(changed) }, contentAlignment = Alignment.Center) { SpaceMark(changed, 36.dp) }
        }
    }
    Choice("Shape", look.shape, listOf("SoftShield","Circle","SoftHexagon","Ribbon","Banner","Square","Shield","Hexagon","Octagon","Seal","None")) {
        update(look.copy(shape = it))
    }
    Toggle("Border", look.border) { update(look.copy(border = it)) }
    ValueSlider("Symbol size", look.scale, .5f..1.35f) { update(look.copy(scale = it)) }
}

@Composable
private fun ColorWell(role: String, initial: Look, close: () -> Unit, accept: (Look) -> Unit) {
    var look by remember { mutableStateOf(initial) }
    var index by remember { mutableIntStateOf(0) }
    val stops = when (role) { "Background" -> look.colors; "Accent" -> listOf(look.accent); else -> listOf(look.field) }
    val color = stops[index]
    val hsv = FloatArray(3).also { AndroidColor.colorToHSV(color or 0xff000000.toInt(), it) }
    var hex by remember(color) { mutableStateOf("%06X".format(color)) }
    fun change(next: Int) {
        val opaque = next and 0xffffff
        look = when (role) {
            "Background" -> look.copy(colors = stops.mapIndexed { i, old -> if (index == i) opaque else old })
            "Accent" -> look.copy(accent = opaque, secondaryAccent = null)
            else -> look.copy(field = opaque)
        }
    }
    Sheet(close) {
        Header(role, { accept(look); close() }, back = close)
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(18.dp)).wear(look),
                contentAlignment = Alignment.Center) { SpaceMark(look, 72.dp) }
            if (role == "Background") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stops.forEachIndexed { i, c ->
                        Box(Modifier.size(38.dp).clip(CircleShape).background(rgb(c))
                            .border(if (index == i) 3.dp else 1.dp, if (index == i) activeColor else secondary, CircleShape)
                            .semantics { contentDescription = "Color ${i + 1}" }.clickable { index = i })
                    }
                    Spacer(Modifier.weight(1f))
                    Glyph(Icons.Rounded.Remove, "Remove color", enabled = stops.size > 1) {
                        look = look.copy(colors = stops.filterIndexed { i, _ -> index != i })
                        index = 0
                    }
                    Glyph(Icons.Rounded.Add, "Add color", enabled = stops.size < 5) {
                        look = look.copy(colors = stops + 0x62a9d8)
                        index = stops.size
                    }
                }
                if (stops.size > 1) {
                    Segments(listOf("Linear", "Radial", "Angular"), look.gradient, { it }) { look = look.copy(gradient = it) }
                    if (look.gradient == "Linear") ValueSlider("Angle", look.angle, 0f..360f, label = "${look.angle.roundToInt()}°") {
                        look = look.copy(angle = it)
                    }
                }
            }
            Group {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(rgb(color), CircleShape))
                    Text("   #", fontWeight = FontWeight.SemiBold)
                    InlineField(hex, "Hex color") { value ->
                        hex = value.removePrefix("#").take(6)
                        if (hex.length == 6) hex.toIntOrNull(16)?.let(::change)
                    }
                }
                Line()
                listOf("Hue","Saturation","Brightness").forEachIndexed { i, label ->
                    val max = if (i == 0) 360f else 1f
                    ValueSlider(label, hsv[i], 0f..max, label = if (i == 0) "${hsv[i].roundToInt()}°" else "${(hsv[i]*100).roundToInt()}%") {
                        hsv[i] = it
                        change(AndroidColor.HSVToColor(hsv))
                    }
                }
            }
        }
    }
}
