// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*

@Composable
fun ProviderChoice(label: String, value: String, custom: Boolean = false, fallback: String? = null, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val prefs = browser.prefs
    val titles = listOfNotNull(fallback) + Engine.entries.map { it.label } + if (custom) prefs.engines.map { it.name } else emptyList()
    Box {
        Option(label, trailing = {
            Engine.entries.find { it.label == value || (fallback == value && it == prefs.engine) }?.let { EngineLogo(it) }
            Text(value, Modifier.widthIn(max = 145.dp), color = secondary, fontSize = 16.sp, maxLines = 2)
            Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(16.dp), tint = secondary)
        }) { open = true }
        DropdownMenu(open, { open = false }) {
            titles.forEach { title ->
                DropdownMenuItem({ Text(title) }, { pick(title); open = false },
                    leadingIcon = {
                        val engine = Engine.entries.find { it.label == title }
                        if (engine != null) EngineLogo(engine) else Icon(Icons.Outlined.Language, null)
                    }, trailingIcon = { if (value == title) Icon(Icons.Rounded.Check, null, tint = activeColor) })
            }
        }
    }
}

@Composable
fun SearchSettings(show: (Panel) -> Unit) {
    val model = browser
    val p = model.prefs
    Group("Search", "Suggestions send search terms to Google, DuckDuckGo or Bing when selected. Other providers and private sessions use local results.") {
        ProviderChoice("Default search", p.custom?.name ?: p.engine.label, custom = true) { name ->
            model.preferences { prefs -> prefs.copy(engine = Engine.entries.find { it.label == name } ?: prefs.engine,
                activeCustomEngine = prefs.engines.find { it.name == name }?.shortcut) }
        }
        Line()
        ProviderChoice("Private windows", p.privateEngine.label) { name ->
            model.preferences { it.copy(privateEngine = Engine.entries.first { engine -> engine.label == name }) }
        }
        Line()
        Toggle("Search suggestions", p.showSuggestions, enabled = !model.privateMode) { value ->
            model.preferences { it.copy(showSuggestions = value) }
        }
        Line()
        Toggle("Tab to search providers", p.tabProviders, "Type a provider’s name or shortcut and press Tab.") { value ->
            model.preferences { it.copy(tabProviders = value) }
        }
        Line()
        StackedChoice("Space to search providers", p.shortcutMode, providerTriggers,
            "Type \$yt and a space to search YouTube.") { value -> model.preferences { it.copy(shortcutMode = value) } }
    }
    Group("Results") {
        Segments(listOf("Sections", "Blended"), if (p.blended) "Blended" else "Sections", { it },
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { value ->
            model.preferences { it.copy(blended = value == "Blended") }
        }
        Line()
        Toggle("Top Hit", p.topHit) { value -> model.preferences { it.copy(topHit = value) } }
        Line()
        Toggle("Prefer open tabs", p.preferTabs) { value -> model.preferences { it.copy(preferTabs = value) } }
        Line()
        Toggle("Show match reasons", p.showReasons, "Show why a result appears, such as “Already open”.") { value ->
            model.preferences { it.copy(showReasons = value) }
        }
    }
    Group("Palette sections", "Move a section up or down to change the order of results.") {
        p.resultOrder.forEachIndexed { i, name ->
            fun move(delta: Int) {
                val order = p.resultOrder.toMutableList()
                order.add(i + delta, order.removeAt(i))
                model.preferences { it.copy(resultOrder = order) }
            }
            if (i > 0) Line()
            Option(name, trailing = {
                Glyph(Icons.Rounded.ArrowUpward, "Move $name up", enabled = i > 0) { move(-1) }
                Glyph(Icons.Rounded.ArrowDownward, "Move $name down", enabled = i < p.resultOrder.lastIndex) { move(1) }
            })
        }
        Line()
        Option("Reset Section Order", color = actionColor) { model.preferences { it.copy(resultOrder = Preferences().resultOrder) } }
    }
    Group("Also show") {
        Toggle("Open tabs", p.suggestTabs) { value -> model.preferences { it.copy(suggestTabs = value) } }
        Line()
        Toggle("History", p.suggestHistory, enabled = !model.privateMode) { value -> model.preferences { it.copy(suggestHistory = value) } }
        Line()
        Toggle("Settings pages and actions", p.showCommands) { value -> model.preferences { it.copy(showCommands = value) } }
        Line()
        Toggle("Calculator", p.showCalculator) { value -> model.preferences { it.copy(showCalculator = value) } }
    }
    Group("Search providers") {
        Option("Manage Search Providers", chevron = true) { show(Panel.SiteSearch) }
    }
}

@Composable
fun Providers() {
    val model = browser
    var name by remember { mutableStateOf("") }
    var shortcut by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    val item = SiteSearch(shortcut.trim().lowercase(), name.trim(), template.trim())
    val existing = providers + model.prefs.engines.filterNot { it.shortcut == editing }
    val conflict = existing.any { it.shortcut == item.shortcut || it.name.equals(item.name, true) }
    fun clear() { name = ""; shortcut = ""; template = ""; editing = null }
    Group(if (editing == null) "New provider" else "Edit provider",
        if (conflict) "Choose a different name and shortcut."
        else "Use an HTTPS search URL with %s in place of the query. For example, https://example.com/search?q=%s") {
        InlineField(name, "Name") { name = it.take(60) }
        Line()
        InlineField(shortcut, "Shortcut") { shortcut = it.take(20) }
        Line()
        InlineField(template, "URL with %s", keyboard = KeyboardType.Uri) { template = it.take(2048) }
        Line()
        Option("Save Provider", color = actionColor, enabled = item.valid() && !conflict) {
            model.preferences { p -> p.copy(engines = p.engines.filterNot { it.shortcut == editing } + item,
                activeCustomEngine = if (editing != null && editing == p.activeCustomEngine) item.shortcut else p.activeCustomEngine) }
            clear()
        }
        if (editing != null) Option("Cancel Edit", color = actionColor, click = ::clear)
    }
    if (model.prefs.engines.isNotEmpty()) Group("Custom") {
        model.prefs.engines.forEach { provider ->
            Option(provider.name, value = provider.shortcut, trailing = {
                Glyph(Icons.Outlined.Delete, "Remove " + provider.name, tint = MaterialTheme.colorScheme.error) {
                    model.preferences { p -> p.copy(engines = p.engines - provider,
                        activeCustomEngine = p.activeCustomEngine?.takeUnless { it == provider.shortcut }) }
                    if (editing == provider.shortcut) clear()
                }
            }) {
                name = provider.name
                shortcut = provider.shortcut
                template = provider.template
                editing = shortcut
            }
        }
    }
    Group("Included") {
        providers.forEachIndexed { index, provider ->
            if (index != 0) Line()
            Option(provider.name, value = "$" + provider.shortcut)
        }
    }
}
