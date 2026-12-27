// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.Look
import kotlin.math.*

private fun plate(name: String): Shape = when (name) {
    "Circle" -> CircleShape
    "Square" -> RoundedCornerShape(24)
    "Shield", "FrenchShield", "SoftShield" -> GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        moveTo(.5f*w, .02f*h)
        cubicTo(.39f*w, .03f*h, .21f*w, .11f*h, .10f*w, .13f*h)
        quadraticTo(.045f*w, .15f*h, .055f*w, .23f*h)
        cubicTo(.065f*w, .60f*h, .10f*w, .78f*h, .46f*w, .97f*h)
        quadraticTo(.5f*w, .99f*h, .54f*w, .97f*h)
        cubicTo(.90f*w, .78f*h, .935f*w, .60f*h, .945f*w, .23f*h)
        quadraticTo(.955f*w, .15f*h, .90f*w, .13f*h)
        cubicTo(.79f*w, .11f*h, .61f*w, .03f*h, .5f*w, .02f*h)
        close()
    }
    "Ribbon", "Banner" -> GenericShape { s, _ ->
        val w = s.width
        val h = s.height
        moveTo(.12f*w, .05f*h)
        lineTo(.88f*w, .05f*h)
        lineTo(.88f*w, .95f*h)
        lineTo(.50f*w, .80f*h)
        lineTo(.12f*w, .95f*h)
        close()
    }
    else -> GenericShape { s, _ ->
        val sides = when (name) { "Octagon" -> 8; "Seal" -> 32; else -> 6 }
        val points = (0 until sides).map { i ->
            val radians = 2 * PI * i / sides - PI / 2
            val radius = if (name == "Seal" && i % 2 == 0) .44f else .5f
            androidx.compose.ui.geometry.Offset(s.width * (.5f + radius * cos(radians).toFloat()),
                s.height * (.5f + radius * sin(radians).toFloat()))
        }
        val start = (points.first() + points.last()) / 2f
        moveTo(start.x, start.y)
        points.forEachIndexed { i, v ->
            val b = (points[(i + 1) % sides] + v) / 2f
            if (name == "SoftHexagon") quadraticTo(v.x, v.y, b.x, b.y) else lineTo(v.x, v.y)
        }
        close()
    }
}

@Composable
fun PrivateGlasses(size: Dp, tint: Color, modifier: Modifier = Modifier, description: String? = null) {
    val label = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(modifier.then(label).size(size)) {
        val unit = this.size.minDimension
        val width = unit * .075f
        val gap = unit * .273f
        val radius = unit * .177f
        val bridge = Path().apply {
            moveTo(center.x - gap + radius, center.y)
            quadraticTo(center.x, center.y - .11f * unit, center.x + gap - radius, center.y)
        }
        drawPath(bridge, tint, style = Stroke(width, cap = StrokeCap.Round))
        for (side in listOf(-1f, 1f)) {
            val origin = androidx.compose.ui.geometry.Offset(center.x + side * gap, center.y)
            drawCircle(tint, radius, origin, style = Stroke(width))
            drawLine(tint, androidx.compose.ui.geometry.Offset(origin.x + side * radius, center.y),
                androidx.compose.ui.geometry.Offset(center.x + side * .495f * unit, center.y), width, StrokeCap.Round)
        }
    }
}

val materialSymbols = mapOf(
    "Key" to Icons.Rounded.Key, "Fish" to Icons.Rounded.Water, "Sun" to Icons.Rounded.WbSunny,
    "Home" to Icons.Rounded.Home, "Person" to Icons.Rounded.Person, "Work" to Icons.Rounded.Work,
    "Code" to Icons.Rounded.Code, "Favorite" to Icons.Rounded.Favorite, "Public" to Icons.Rounded.Public,
    "School" to Icons.Rounded.School, "Music" to Icons.Rounded.MusicNote, "Travel" to Icons.Rounded.Flight,
    "Trees" to Icons.Rounded.Forest, "Camera" to Icons.Rounded.CameraAlt, "Flower" to Icons.Rounded.LocalFlorist,
    "Game" to Icons.Rounded.SportsEsports, "Pets" to Icons.Rounded.Pets, "Star" to Icons.Rounded.Star,
    "Boat" to Icons.Rounded.Sailing, "Bolt" to Icons.Rounded.Bolt, "Coffee" to Icons.Rounded.Coffee
)

@Composable
fun SpaceMark(look: Look, size: Dp, modifier: Modifier = Modifier) {
    if (look.name == "Private" && look.symbol == "Key") {
        PrivateGlasses(size, if (size < 20.dp) Color(0xffbb7ce9) else Color.White, modifier = modifier)
        return
    }
    val shape = remember(look.shape) { plate(look.shape) }
    val isPlain = look.shape == "None"
    val heraldic = look.symbol in charges && look.symbol !in listOf("BrightStar","Moon","Spark","Sprout","Chevrons","Lens")
    val sun = look.symbol == "Sun" && look.shape == "Circle"
    val side = if (isPlain) .94f else if (sun) .48f else if (heraldic) .65f else .76f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (sun) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = this.size.minDimension * .5f
                val triangle = Path().apply {
                    moveTo(center.x, center.y - radius)
                    lineTo(center.x - radius * .073f, center.y - radius * .805f)
                    lineTo(center.x + radius * .073f, center.y - radius * .805f)
                    close()
                }
                repeat(12) { i ->
                    rotate(i * 30f) { drawPath(triangle, look.accentColor) }
                }
            }
        }
        if (!isPlain) {
            val edge = if (look.border || heraldic) Modifier.border(size * .035f, look.accentColor, shape) else Modifier
            Box(Modifier.fillMaxSize(if (sun) .775f else .96f).shadow(size * .06f, shape, clip = false)
                .background(Brush.verticalGradient(listOf(lerp(rgb(look.field), Color.White, .07f),
                    rgb(look.field), lerp(rgb(look.field), Color.Black, .1f))), shape).then(edge))
            if (look.secondaryAccent != null || look.border)
                Box(Modifier.fillMaxSize(.84f).border(size * .021f, rgb(look.secondaryAccent ?: look.accent), shape))
        }
        val glyph = Modifier.offset(y = if (look.shape.endsWith("Shield")) -(size * .035f) else 0.dp)
            .size(size * (side * look.scale).coerceIn(.22f, 1f))
        val resource = charges[look.symbol]
        when {
            resource != null -> Icon(painterResource(resource), null, glyph, tint = look.accentColor)
            look.symbol in materialSymbols -> Icon(materialSymbols.getValue(look.symbol), null, glyph, tint = look.accentColor)
            else -> Text(look.symbol.take(6), fontSize = (size.value * .52 * look.scale).sp, maxLines = 1)
        }
    }
}
