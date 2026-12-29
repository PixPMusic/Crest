// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.pauldavis.crest.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.BrowserModel
import com.pauldavis.crest.R
import com.pauldavis.crest.model.Appearance
import com.pauldavis.crest.model.Look
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

val Ink = Color(0xff172238)
val Slate = Color(0xff2b3a5c)
val Blue = Color(0xff2b6cc4)
val Sky = Color(0xff62a9d8)
val Coral = Color(0xffe9604b)
val Sage = Color(0xff8dbf9a)
val Butter = Color(0xfff2c14e)
val Paper = Color(0xfffffdf7)
val Cream = Color(0xfffbf5e6)
val Charcoal = Color(0xff28251f)
val Cinder = Color(0xff181612)
fun rgb(color: Int) = Color(color or 0xff000000.toInt())

val LocalBrowser = staticCompositionLocalOf<BrowserModel> { error("Missing browser") }
val LocalDark = compositionLocalOf { false }
val LocalPaper = compositionLocalOf { false }
val LocalMenuFill = compositionLocalOf<Color?> { null }
val browser: BrowserModel @Composable get() = LocalBrowser.current
val dark: Boolean @Composable get() = LocalDark.current
val ink: Color @Composable get() = LocalContentColor.current
val secondary: Color @Composable get() = ink.copy(alpha = .65f)
val activeColor: Color @Composable get() = MaterialTheme.colorScheme.primary
val formColor: Color @Composable get() = LocalMenuFill.current ?: if (LocalPaper.current) Slate else if (dark) Color(0xff1d1d1f) else Color.White
val canvasColor: Color @Composable get() = if (dark) Color(0xff101012) else Color(0xfff2f2f7)
val actionColor: Color @Composable get() = if (dark) Color(0xff82b4fc) else Color(0xff225cac)

@Composable
fun BrowserTheme(model: BrowserModel, content: @Composable () -> Unit) {
    val isDark = when (model.prefs.appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Dark -> true
        Appearance.Light -> false
    }
    CompositionLocalProvider(LocalBrowser provides model) { Tone(isDark, content = content) }
}

@Composable
fun Tone(isDark: Boolean, paper: Boolean = false, content: @Composable () -> Unit) {
    val scheme = remember(isDark, paper) {
        if (isDark) darkColorScheme(
            primary = Color(0xff7aaaeb), onPrimary = Ink, primaryContainer = Color(0xff294a76),
            onPrimaryContainer = Color.White, background = if (paper) Ink else Color(0xff101012),
            surface = if (paper) Slate else Color(0xff252527), onSurface = Color.White,
            surfaceContainer = Color(0xff292b30), surfaceContainerLow = Color(0xff202329),
            surfaceContainerHigh = Color(0xff353941), secondaryContainer = Color(0xff3a4555), onSecondaryContainer = Paper,
            onSurfaceVariant = Color(0xffc2c4cd), outline = Color(0xff777a84), error = Color(0xffff8376)
        ) else lightColorScheme(
            primary = Blue, onPrimary = Color.White, primaryContainer = Color(0xffdeebff),
            onPrimaryContainer = Ink, background = Color(0xfff2f2f7),
            surface = Color.White, onSurface = Color(0xff151519), surfaceContainer = Color(0xffe9eef3),
            surfaceContainerLow = Color(0xfff4f7fa), surfaceContainerHigh = Color(0xffe0e8f2),
            secondaryContainer = Color(0xffd9e8ff), onSecondaryContainer = Ink, onSurfaceVariant = Color(0xff545963),
            outline = Color(0xff858998), error = Color(0xffbb302e)
        )
    }
    val type = remember {
        val base = Typography()
        base.copy(bodyLarge = base.bodyLarge.copy(letterSpacing = (-.1).sp, lineHeight = 22.sp),
            bodyMedium = base.bodyMedium.copy(letterSpacing = 0.sp),
            labelLarge = base.labelLarge.copy(letterSpacing = 0.sp))
    }
    MaterialTheme(colorScheme = scheme, typography = type) {
        CompositionLocalProvider(LocalDark provides isDark, LocalPaper provides paper,
            LocalContentColor provides scheme.onSurface, content = content)
    }
}

private val faces = mutableMapOf<Pair<Int, Int>, FontFamily>()
fun display(size: Int, weight: Int = 800): TextStyle {
    val family = faces.getOrPut(size to weight) {
        FontFamily(Font(R.font.allo, weight = FontWeight(weight), variationSettings = FontVariation.Settings(
            FontVariation.weight(weight), FontVariation.Setting("ROND", 100f),
            FontVariation.Setting("opsz", size.coerceIn(9, 32).toFloat())
        )))
    }
    return TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = FontWeight(weight),
        lineHeight = (size * 1.18).sp, letterSpacing = if (size >= 30) (-.5).sp else 0.sp)
}

@Composable
fun Mark(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.crest), contentDescription = null,
        modifier = modifier.size(size).background(Ink, RoundedCornerShape(25)))
}

val Look.isDark: Boolean get() = when (text) {
    "Light" -> true
    "Dark" -> false
    else -> colors.map { rgb(it).luminance().toDouble() }.average() < .32
}
val Look.foreground get() = if (isDark) Color.White else Ink
val Look.accentColor get() = rgb(accent)

// A repeatable, tiled paper grain avoids per-frame pixel allocation.
private val grain by lazy {
    val random = Random(247)
    val pixels = IntArray(128 * 128) {
        val v = random.nextInt(256)
        android.graphics.Color.rgb(v, v, v)
    }
    ShaderBrush(BitmapShader(Bitmap.createBitmap(pixels, 128, 128, Bitmap.Config.ARGB_8888),
        Shader.TileMode.REPEAT, Shader.TileMode.REPEAT))
}

fun Modifier.paper() = background(Ink).drawWithCache {
    onDrawBehind { drawRect(grain, alpha = .080f, blendMode = BlendMode.Overlay) }
}

fun Modifier.wear(look: Look) = drawWithCache {
    val colors = look.colors.map(::rgb).let { if (it.size == 1) it + it else it }
    val radians = Math.toRadians(look.angle.toDouble())
    val direction = Offset(cos(radians).toFloat(), sin(radians).toFloat())
    val center = Offset(size.width / 2, size.height / 2)
    val radius = maxOf(1f, abs(direction.x) * center.x + abs(direction.y) * center.y)
    val wash = when (look.gradient) {
        "Radial" -> Brush.radialGradient(colors, center, maxOf(1f, center.getDistance()))
        "Angular" -> Brush.sweepGradient(colors + colors.first(), center)
        else -> Brush.linearGradient(colors, center - direction * radius, center + direction * radius)
    }
    val pattern = rgb(look.field).copy(alpha = .18f)
    val step = 26.dp.toPx()
    onDrawBehind {
        drawRect(if (look.isDark) Ink else Paper)
        drawRect(wash, alpha = look.intensity)
        when (look.pattern) {
            "Stripes" -> {
                var x = -size.height
                while (x < size.width) {
                    drawLine(pattern, Offset(x, 0f), Offset(x + size.height, size.height), step * .48f)
                    x += step
                }
            }
            "Dots" -> {
                var y = step / 2
                while (y < size.height) {
                    var x = step / 2
                    while (x < size.width) {
                        drawCircle(pattern, step * .12f, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            "Rings" -> {
                var r = step
                while (r < size.maxDimension * 1.5f) {
                    drawCircle(pattern, r, Offset(size.width, 0f), style = Stroke(step * .42f))
                    r += step
                }
            }
        }
        if (look.texture > 0f) drawRect(grain, alpha = look.texture * .25f, blendMode = BlendMode.Overlay)
    }
}
