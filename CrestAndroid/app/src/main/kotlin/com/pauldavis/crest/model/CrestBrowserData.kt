// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.util.UUID
import kotlin.math.roundToInt

/**
 * An import adapter for CrestCore's BrowserDataFile versions 1–5.
 * Whitelist workspace fields. No archived tabs, history, browser preferences, credentials,
 * extension state or native pages become part of the Android document. Imported Spaces have
 * no shared profile by default because the upstream format omits the profile relationship.
 */
internal object CrestBrowserData {
    const val FORMAT = "com.pauldavis.crest.browser-data"

    fun read(root: JsonObject): WorkspaceDocument {
        require(root.text("format") == FORMAT)
        require(root.get("schemaVersion")?.toString()?.toIntOrNull() in 1..5)
        requireNotNull(root.number("exportedAt"))
        require(!root.flag("privateMode") && !root.flag("isPrivate"))
        val spaces = root.rows("spaces", MAX_SPACES)
        require(spaces.isNotEmpty())
        return WorkspaceDocument(spaces = spaces.map { workspace(it) })
    }

    internal fun workspace(source: JsonObject, stable: Boolean = false): WorkspaceDocument.Workspace {
        require(!source.flag("privateMode") && !source.flag("isPrivate"))
        val name = requireNotNull(source.text("name")).trim()
        require(name.isNotEmpty() && name.length <= 200)
        val look = source.look()
        // Crest gives each imported record a new identity. Scope the source IDs to their
        // Space, since two exported Spaces can refer to the same original pin.
        val identities = mutableMapOf<String, String>()
        fun mapId(key: String) = identities.getOrPut(key) { if (stable) key.lowercase() else newId() }
        val seen = hashSetOf<String>()
        fun register(item: JsonObject): String {
            val key = requireNotNull(item.id("id"))
            require(seen.add(key))
            return mapId(key)
        }
        val folders = source.rows("folders", MAX_FOLDERS).map { record ->
            val section = placement(record.text("location") ?: "saved")
            require(section != Placement.Pinned)
            Folder(id = register(record), placement = section, name = requireNotNull(record.text("title")),
                parentId = record.id("parentID")?.let(::mapId), expanded = !record.flag("isCollapsed"),
                isGroup = record.flag("isGroup"), tint = record.value("color")?.let(::color),
                emoji = record.emoji("symbol"))
        }
        val tabs = source.rows("tabs", MAX_WEB_TABS).mapNotNull { record ->
            require(!record.flag("isPrivate") && !record.flag("privateMode"))
            val key = register(record)
            val url = record.text("url") ?: return@mapNotNull null
            require(record.value("nativeContent") == null && Address.isWeb(url))
            val section = placement(requireNotNull(record.text("placement")))
            val root = record.text("savedURL")
            require(root == null || Address.isWeb(root))
            val folder = record.id("folderID")?.let(::mapId)
            val split = record.id("splitGroupID")?.let(::mapId)
            require(section != Placement.Pinned || (split == null && folder == null))
            Tab(id = key, kind = Kind.Web, title = record.text("title").orEmpty().ifBlank { Address.display(url) },
                lastUsed = if (stable) requireNotNull(record.number("lastActivatedAt")).toLong() else now(),
                url = url, root = if (section == Placement.Open) null else root ?: url,
                placement = section, folderId = folder, splitId = split, emoji = record.emoji("symbol"))
        }
        require(tabs.count { it.placement == Placement.Pinned } <= MAX_PINS)
        val groups = tabs.mapNotNull { it.splitId }.toSet()
        require(seen.none { identities[it] in groups })
        val styles = if (source.value("splitGroups") == null) emptyMap() else {
            source.rows("splitGroups", MAX_WEB_TABS / 2).associate { record ->
                val key = register(record)
                require(key in groups)
                key to SplitStyle(title = record.text("customTitle")?.trim()?.ifBlank { null },
                    emoji = record.emoji("customIconSymbol"), tint = record.value("tint")?.let(::color),
                    collapsed = record.flag("isCollapsed"))
            }
        }
        return WorkspaceDocument.Workspace(if (stable) requireNotNull(source.id("id")).lowercase() else newId(), name,
            if (stable) source.id("parentID")?.lowercase() else null, look, folders, tabs, styles,
            separatesPinnedTabs = stable && source.flag("separatesPinnedTabs"))
    }

    private fun placement(value: String) = when (value) {
        "current" -> Placement.Open
        "pinned" -> Placement.Pinned
        "saved" -> Placement.Saved
        else -> throw IllegalArgumentException("Unsupported tab section")
    }

    private fun JsonObject.value(key: String) = get(key)?.takeUnless { it.isJsonNull }
    private fun JsonObject.text(key: String) = value(key)?.asJsonPrimitive?.also { require(it.isString) }?.asString
    private fun JsonObject.number(key: String) = value(key)?.asJsonPrimitive?.also { require(it.isNumber) }
        ?.asDouble?.also { require(it.isFinite()) }
    private fun JsonObject.flag(key: String) = value(key)?.asJsonPrimitive?.also { require(it.isBoolean) }?.asBoolean ?: false
    private fun JsonObject.id(key: String) = text(key)?.let { raw ->
        UUID.fromString(raw).toString().also { require(raw.equals(it, ignoreCase = true)) }
    }
    private fun JsonObject.rows(key: String, limit: Int) = requireNotNull(value(key)).asJsonArray
        .also { require(it.size() <= limit) }.map { it.asJsonObject }
    private fun JsonObject.emoji(key: String) = text(key)?.takeIf { it.startsWith("crest.emoji:") }
        ?.substringAfter(':')?.trim()?.takeIf { it.isNotBlank() && it.length <= 32 }

    private fun color(value: JsonElement): Int? {
        if (value.isJsonPrimitive) return when (value.asString) {
            "ink" -> 0x14263b; "indigo" -> 0x4a4094; "ocean" -> 0x386ba3; "sky" -> 0x59a8d6
            "teal" -> 0x1f7d85; "sage" -> 0x638f6b; "gold" -> 0xe0ab40; "ember" -> 0xd94533
            "rose" -> 0xb8406b; "sand" -> 0xd1b88f; else -> null
        }
        fun channel(key: String) = (requireNotNull(value.asJsonObject.number(key)).coerceIn(0.0, 1.0) * 255).roundToInt()
        return (channel("red") shl 16) or (channel("green") shl 8) or channel("blue")
    }

    /** Keep the background stops, legibility, gradient, compatible icon and texture.
     * Unsupported heraldry falls back to the source accent's house design. */
    private fun JsonObject.look(): Look {
        val base = when (text("accent")) {
            "indigo" -> templates.first()
            "orange" -> templates.first { it.name == "Sun" }
            "teal" -> templates.first { it.name == "Meadow" }
            "rose" -> templates.first { it.name == "Lion" }
            else -> throw IllegalArgumentException("Unsupported accent")
        }
        val branding = value("branding")?.asJsonObject ?: return base
        val crest = branding.value("crest")?.asJsonObject
        val emblem = crest?.value("charge")?.asJsonObject?.text("value") ?: crest?.text("symbol")
        val design = templates.firstOrNull { it.symbol.equals(emblem, ignoreCase = true) } ?: base
        val stops = branding.value("colors")?.asJsonArray?.mapNotNull(::color).orEmpty()
        val custom = branding.value("colorGradients")?.asJsonArray?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
        val first = stops.firstOrNull()
        val colors = when {
            first == null -> design.colors
            branding.text("themeMode") == "gradient" -> stops.take(5)
            custom != null -> (listOf(first) + custom.value("colors")?.asJsonArray?.mapNotNull(::color).orEmpty()).take(5)
            else -> listOf(first)
        }
        val angle = custom?.number("angle") ?: branding.number("gradientAngle") ?: design.angle.toDouble()
        val texture = if (branding.has("showsTexture") && !branding.flag("showsTexture")) 0f
            else (branding.number("textureStrength") ?: if (branding.flag("showsTexture")) 1.0 else 0.0).toFloat().coerceIn(0f, 1f)
        return design.copy(colors = colors, accent = branding.value("symbolColor")?.let(::color) ?: stops.getOrNull(1) ?: design.accent,
            field = stops.getOrNull(2) ?: design.field, angle = ((angle % 360.0 + 360.0) % 360.0).toFloat(),
            texture = texture, border = crest?.flag("showsOutline") == true,
            gradient = when (custom?.text("kind") ?: branding.text("gradientKind")) {
                "radial" -> "Radial"; "angular" -> "Angular"; else -> "Linear"
            },
            text = when (branding.text("textColorMode")) { "light" -> "Light"; "dark" -> "Dark"; else -> "Automatic" },
            pattern = when (branding.text("bannerPattern")) {
                "stripes", "diagonal" -> "Stripes"; "dots" -> "Dots"; "rings" -> "Rings"; else -> "Solid"
            },
            intensity = (branding.number("bannerStrength") ?: 1.0).coerceIn(0.0, 1.0).toFloat())
    }
}
