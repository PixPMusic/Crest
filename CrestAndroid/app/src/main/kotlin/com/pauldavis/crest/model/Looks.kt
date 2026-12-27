// SPDX-License-Identifier: MPL-2.0
// Tincture, SpaceHouse and SpacePalette values from CrestCore 3e91092, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

/** Six-digit sRGB colors. Each Space keeps a copy so new defaults cannot recolor it. */
data class Look(
    val name: String,
    val colors: List<Int>,
    val accent: Int,
    val field: Int,
    val symbol: String,
    val shape: String,
    val angle: Float = 90f,
    val texture: Float = 0f,
    val text: String = "Automatic",
    val gradient: String = "Linear",
    val pattern: String = "Solid",
    val intensity: Float = 1f,
    val scale: Float = 1f,
    val border: Boolean = false,
    val secondaryAccent: Int? = null,
) {
    fun withPalette(palette: Palette) = copy(
        colors = palette.colors, accent = palette.accent, angle = palette.angle, texture = palette.texture,
        gradient = "Linear", secondaryAccent = null
    )
}

data class Palette(val name: String, val colors: List<Int>, val accent: Int, val angle: Float = 90f, val texture: Float = 0f)

val templates = listOf(
    Look("Crest", listOf(0x172238, 0x2e4b68, 0x5a9bc8), 0xf2c14e, 0xe9604b, "BrightStar", "SoftShield", angle = 75f),
    Look("Moon", listOf(0x1e2945, 0x2f4e7e), 0xfbf5e6, 0x5a9bc8, "Moon", "Circle"),
    Look("Summit", listOf(0xfbf5e6, 0xf6e0a0), 0x172238, 0xf2c14e, "Chevrons", "SoftHexagon"),
    Look("Lens", listOf(0xeef5ea, 0xcbe2cf), 0x172238, 0x8dbf9a, "Lens", "Ribbon"),
    Look("Spark", listOf(0x2a1e3a, 0x59304f), 0xf2c14e, 0xe9604b, "Spark", "Circle"),
    Look("Grove", listOf(0x1e2b22, 0x3e5c43), 0xfbf5e6, 0x8dbf9a, "Sprout", "SoftShield"),
    Look("Winter", listOf(0x32424f), 0xb9deee, 0x4d5d6b, "Direwolf", "FrenchShield"),
    Look("Lion", listOf(0x6e1724, 0x4e0e2e), 0xebc669, 0x8f363e, "Lion", "Shield", secondaryAccent = 0xe09a46),
    Look("Storm", listOf(0x1f2e47, 0x214d62), 0xdeb866, 0x384863, "Stag", "Hexagon", texture = 0.35f),
    Look("Dragon", listOf(0x37120d, 0x6c0b04, 0xa63c00), 0xfbd26b, 0x532b25, "Dragon", "Shield", texture = 0.4f),
    Look("Meadow", listOf(0x1e5b34, 0x457740), 0xf6c79a, 0x3d784f, "Rose", "Circle", texture = 0.2f),
    Look("Iron", listOf(0x1a2024, 0x1d3538), 0xe1b85c, 0x32393e, "Kraken", "Octagon", texture = 0.5f, secondaryAccent = 0x69af97),
    Look("River", listOf(0x005494, 0x00829c), 0xdbebf3, 0x2672b7, "Fish", "Banner"),
    Look("Sun", listOf(0xa73a1b, 0xc06420, 0xca883e), 0xf9d46b, 0xc9593b, "Sun", "Circle", angle = 160f, texture = 0.45f),
    Look("Vigil", listOf(0x17181b), 0xe4ddd0, 0x2f3034, "Raven", "Seal", texture = 0.3f),
)
val privateLook = Look("Private", listOf(0x592f6e), 0xffffff, 0x944dc2, "Key", "None")

val palettes = listOf(
    Palette("Crest", templates.first().colors, templates.first().accent, angle = 75f),
    Palette("Blossom", listOf(0xfed0dc, 0xffd8c6), 0xc76174),
    Palette("Lagoon", listOf(0xc0eddf, 0xbae7f5), 0x0089a0),
    Palette("Lilac", listOf(0xdfd4f8, 0xccdfff), 0x8168be),
    Palette("Linen", listOf(0xf6e5cf, 0xfdddcf), 0xbf6e3e, texture = 0.5f),
    Palette("Sunset", listOf(0xf6886c, 0xf3ae58), 0xfff7eb, texture = 0.2f),
    Palette("Ocean", listOf(0x359bd9, 0x36baba), 0xdffcfd),
    Palette("Orchid", listOf(0xa563d1, 0xdf6aa6), 0xfff0fd),
    Palette("Citrus", listOf(0xb4db68, 0xedda63), 0x34622a),
    Palette("Midnight", listOf(0x17274b, 0x362b60), 0xb4d5f8, texture = 0.2f),
    Palette("Forest", listOf(0x0a3723, 0x004442), 0xb9ddb1, texture = 0.25f),
    Palette("Ember", listOf(0x52151a, 0x6f1b0d), 0xf3c898, texture = 0.35f),
    Palette("Plum", listOf(0x411a3e, 0x3f2b5f), 0xebcce8),
)
