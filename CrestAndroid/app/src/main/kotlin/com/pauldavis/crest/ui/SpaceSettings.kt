// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.web.LocalPages

@Composable
fun SpaceSettings(selected: Space, select: (String) -> Unit, show: (Panel) -> Unit) {
    val model = browser
    val all = model.session.orderedSpaces
    val parents = all.filter { it.parentId == null }
    val siblings = all.filter { it.parentId == selected.parentId }
    val group = all.filter { it.profileId == selected.profileId }
    val index = siblings.indexOfFirst { it.id == selected.id }
    val prefs = model.prefs
    val error = MaterialTheme.colorScheme.error
    var deleting by remember { mutableStateOf(false) }
    var archiving by remember { mutableStateOf(false) }
    fun create(parent: String?) {
        model.update { it.addSpace(parent) }
        model.showTabs()
    }
    fun change(edit: (Space) -> Space) = model.editSpace(selected.id, edit)
    Group("Spaces") {
        parents.forEachIndexed { i, space ->
            if (i > 0) Line()
            Option(space.label, leading = { SpaceMark(space.look, 20.dp) }, trailing = {
                if (space.id == selected.profileId) Icon(Icons.Rounded.Check, "Selected", tint = activeColor)
            }) { select(space.id) }
        }
        Line()
        Option("Order", trailing = {
            Glyph(Icons.Rounded.ArrowUpward, "Move up", size = 38.dp, enabled = index > 0) { model.update { it.moveSpace(selected.id, -1) } }
            Glyph(Icons.Rounded.ArrowDownward, "Move down", size = 38.dp, enabled = index < siblings.lastIndex) {
                model.update { it.moveSpace(selected.id, 1) }
            }
            Glyph(Icons.Rounded.Add, "New Space", Modifier.background(ink.copy(.07f), CircleShape), size = 38.dp) { create(null) }
        })
    }
    Group {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { space ->
                val active = selected.id == space.id
                val shape = RoundedCornerShape(14.dp)
                Box(Modifier.size(54.dp, 46.dp).clip(shape)
                    .border(if (active) 2.dp else 1.dp, ink.copy(if (active) .15f else .05f), shape)
                    .semantics { contentDescription = space.label + " Space"; this.selected = active }
                    .clickable { select(space.id) }, contentAlignment = Alignment.Center) { SpaceMark(space.look, 24.dp) }
            }
            Glyph(Icons.Rounded.Add, "Add Sub-Space") { create(selected.profileId) }
        }
    }
    Group("Appearance") {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { show(Panel.SpaceEditor) }
            .padding(horizontal = 24.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SpaceMark(selected.look, 34.dp)
            Column(Modifier.weight(1f)) {
                Text(selected.label, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Foot("Name, crest, colors,\nand background", size = 15)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = secondary)
        }
    }
    val pinHelp = if (group.size > 1)
        "By default, all Sub-Spaces share the primary Space’s pins. Turn on Separate Pinned Tabs to restore each Space’s own pins."
    else null
    Group("Browsing", pinHelp) {
        if (group.size > 1) {
            Toggle("Separate Pinned Tabs", group.first().separatesPinnedTabs) { separate ->
                model.update { it.separatePinnedTabs(selected.id, separate) }
            }
            Line()
        }
        val default = "Default (${prefs.custom?.name ?: prefs.engine.label})"
        ProviderChoice("Search with", selected.engine?.label ?: default, fallback = default) { value ->
            change { it.copy(engine = Engine.entries.find { engine -> engine.label == value }) }
        }
        Line()
        val choices = listOf("Default (" + (if (prefs.showSuggestions) "On" else "Off") + ")", "On", "Off")
        Choice("Search suggestions", choices[when (selected.suggestions) { true -> 1; false -> 2; null -> 0 }],
            choices, enabled = !model.privateMode) { value ->
            change { it.copy(suggestions = if (value == choices.first()) null else value == "On") }
        }
        Line()
        Choice("Archive current tabs", selected.cleanup.label, Cleanup.entries.map { it.label }) { value ->
            change { it.copy(cleanup = Cleanup.entries.first { item -> item.label == value }) }
        }
        Line()
        Option("Archive Now", color = actionColor) { archiving = true }
    }
    Group("Privacy", if (LocalPages.current.supportsIsolation)
        "Sub-Spaces share history, downloads and website data with their parent Space."
        else "Update Android System WebView for separate website data in each Space.") {
        Toggle("Save history", selected.saveHistory, enabled = !model.privateMode) { value ->
            change { it.copy(saveHistory = value) }
        }
        Line()
        Choice("Ad Blocking", when (selected.blockAds) { true -> "On"; false -> "Off"; else -> "Default" },
            listOf("Default", "On", "Off")) { value ->
            change { it.copy(blockAds = if (value == "Default") null else value == "On") }
        }
        Line()
        Option("Privacy & Permissions", chevron = true) { show(Panel.Privacy) }
    }
    Group {
        Option("Open Space", Icons.AutoMirrored.Rounded.OpenInNew, color = actionColor) { model.showSpace(selected.id) }
        if (parents.size > 1 || selected.parentId != null) {
            Line()
            Option("Delete Space…", Icons.Rounded.DeleteOutline, color = error) { deleting = true }
        }
    }
    if (deleting) Confirm("Delete ${selected.label}?", "Its tabs, folders and any Sub-Spaces will be removed from this device.",
        "Delete", { deleting = false }) {
        deleting = false
        model.update { it.deleteSpace(selected.id) }
        select(model.space.id)
    }
    if (archiving) Confirm("Archive open tabs?", "Move open tabs in ${selected.label} to the Archive. Pinned and saved tabs stay in place.",
        "Archive", { archiving = false }) {
        change { it.clear(false) }
        archiving = false
    }
}
