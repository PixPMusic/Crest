// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Tab

@Composable
internal fun SelectionHeader(ids: Set<String>) {
    val model = browser
    val all = model.space.webIds
    val complete = all.isNotEmpty() && ids == all
    BackHandler(model.overlay == null) { model.endSelection() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(72.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(Icons.Rounded.Close, "Cancel selection", click = model::endSelection)
        Text(if (ids.isEmpty()) "Select tabs" else "${ids.size} selected",
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton({ model.startSelection(if (complete) emptySet() else all) },
            colors = ButtonDefaults.textButtonColors(contentColor = ink)) {
            Text(if (complete) "Deselect all" else "Select all")
        }
    }
}

@Composable
internal fun SelectionBar(ids: Set<String>) {
    val model = browser
    val chosen = model.space.members(ids)
    val enabled = chosen.isNotEmpty()
    val saved = enabled && chosen.all { it.placement == Placement.Saved }
    val pinned = enabled && chosen.all { it.placement == Placement.Pinned }
    fun place(to: Placement) {
        model.editSpace { it.fileTabs(ids, to) }
        model.endSelection()
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        .height(56.dp).clip(MaterialTheme.shapes.extraLarge).background(ink.copy(.12f)),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Glyph(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            if (pinned) "Unpin selected tabs" else "Pin selected tabs", enabled = enabled) {
            place(if (pinned) Placement.Open else Placement.Pinned)
        }
        Glyph(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
            if (saved) "Unsave selected tabs" else "Save selected tabs", enabled = enabled) {
            place(if (saved) Placement.Open else Placement.Saved)
        }
        Glyph(Icons.Outlined.ViewWeek, "Combine in Split View",
            enabled = chosen.size in 2..4 && chosen.none { it.splitId != null }) { model.combineSelection(ids) }
        Glyph(Icons.Rounded.MoreHoriz, "Selection actions", enabled = enabled) { model.overlay = Overlay.Selection }
    }
}

@Composable
internal fun SelectionRow(tab: Tab, selected: Boolean, modifier: Modifier, click: () -> Unit) {
    val enabled = tab.kind == Kind.Web
    val foreground = if (selected) Ink else ink
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
        .background(if (selected) Paper.copy(.88f) else androidx.compose.ui.graphics.Color.Transparent)
        .semantics { this.selected = selected }
        .clickable(role = Role.Checkbox, enabled = enabled, onClick = click)
        .padding(start = 12.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides foreground) {
            TabMark(tab)
            Text(tab.label, Modifier.weight(1f), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (enabled) foreground else secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (enabled) Icon(if (selected) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                null, Modifier.size(23.dp), tint = if (selected) Blue else secondary)
        }
    }
}

private fun BrowserModel.combineSelection(ids: Set<String>) {
    val result = space.combine(ids)
    if (result == space) return
    resetChrome()
    update { it.change(result.id) { result }.copy(showingPage = true) }
}

private enum class ListAction { Main, Folder, Space }

@Composable
internal fun SelectionMenu() {
    val model = browser
    val origin = model.space
    val ids = model.selection.orEmpty()
    val tabs = origin.members(ids)
    if (tabs.isEmpty()) { LaunchedEffect(Unit) { model.endSelection() }; return }
    val n = tabs.size
    val label = if (n == 1) "1 tab" else "$n tabs"
    val context = LocalContext.current
    var section by remember { mutableStateOf(ListAction.Main) }
    var newFolder by remember { mutableStateOf<Folder?>(null) }
    var remove by remember { mutableStateOf(false) }
    fun up() {
        if (section == ListAction.Main) model.dismiss() else section = ListAction.Main
    }
    fun commit(action: (Space) -> Space) {
        if (model.space.id == origin.id) model.editSpace(origin.id) { current ->
            if (current.members(ids).size == n) action(current) else current
        }
        model.endSelection()
    }
    fun place(placement: Placement, folder: Folder? = null) = commit { it.fileTabs(ids, placement, folder) }
    val saved = tabs.all { it.placement == Placement.Saved }
    val pinned = tabs.all { it.placement == Placement.Pinned }
    val title = when (section) {
        ListAction.Main -> "$label selected"
        ListAction.Folder -> "Move to Folder"
        ListAction.Space -> "Move to Space"
    }
    MenuSheet(title, ::up) {
        if (section != ListAction.Main) Group {
            Option("Back", Icons.AutoMirrored.Rounded.ArrowBack, click = ::up)
        }
        when (section) {
            ListAction.Main -> {
                Group {
                    Option("Copy Link URLs", Icons.Rounded.Link) {
                        val links = tabs.joinToString("\n") { Address.forCopy(it.url, model.prefs.clearTracking) }
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Links", links))
                        model.endSelection()
                        model.tell("Links copied")
                    }
                    Option(if (pinned) "Unpin Tabs" else "Pin Tabs", Icons.Outlined.PushPin) {
                        place(if (pinned) Placement.Open else Placement.Pinned)
                    }
                    Option(if (saved) "Unsave Tabs" else "Save Tabs", Icons.Outlined.BookmarkBorder) {
                        place(if (saved) Placement.Open else Placement.Saved)
                    }
                    Option("Move to Open Tabs", Icons.Outlined.Tab) { place(Placement.Open) }
                    Option("Move to Folder", Icons.Outlined.Folder, chevron = true) { section = ListAction.Folder }
                    if (model.session.spaces.size > 1) Option("Move to Space", Icons.Outlined.GridView, chevron = true) {
                        section = ListAction.Space
                    }
                }
                Group {
                    if (tabs.any { it.splitId != null }) Option("Separate Selected Splits", Icons.Outlined.ViewStream) {
                        commit { it.separateGroups(ids) }
                    } else Option("Combine in Split View", Icons.Outlined.ViewWeek, enabled = n in 2..4) {
                        model.combineSelection(ids)
                    }
                    val keep = tabs.any { !it.keepLoaded }
                    Option(if (keep) "Keep Pages Loaded" else "Stop Keeping Pages Loaded",
                        if (keep) Icons.Outlined.Lock else Icons.Outlined.LockOpen) {
                        commit { s -> s.copy(tabs = s.tabs.map { if (it.id in ids) it.copy(keepLoaded = keep) else it }) }
                    }
                    Option("Duplicate Tabs", Icons.Rounded.ContentCopy) { commit { it.duplicateTabs(ids, model.prefs.newTabFirst) } }
                    Option("Unload Pages", Icons.Rounded.Remove) { commit { it.unloadTabs(ids) } }
                    Option(if (model.privateMode) "Close Selected Tabs" else "Archive Selected Tabs", Icons.Outlined.Archive,
                        color = MaterialTheme.colorScheme.error) { remove = true }
                }
            }
            ListAction.Folder -> {
                Group {
                    Option("New Group", Icons.Rounded.Layers) { newFolder = Folder(placement = Placement.Open, isGroup = true) }
                    Option("New Open Tabs Folder", Icons.Outlined.CreateNewFolder) { newFolder = Folder(placement = Placement.Open) }
                    Option("New Saved Folder", Icons.Outlined.CreateNewFolder) { newFolder = Folder() }
                }
                if (origin.folders.isNotEmpty()) Group {
                    origin.folders.forEach { folder ->
                        Option(folder.name, if (folder.isGroup) Icons.Rounded.Layers else Icons.Outlined.Folder,
                            detail = origin.folderPath(folder)) { place(folder.placement, folder) }
                    }
                }
            }
            ListAction.Space -> Group {
                model.session.orderedSpaces.filterNot { it.id == origin.id }.forEach { other ->
                    Option(other.label, leading = { SpaceMark(other.look, 25.dp) }) {
                        if (model.space.id == origin.id) model.update { it.moveTabs(ids, other.id) }
                        if (model.prefs.followMoved) model.showSpace(other.id) else model.endSelection()
                    }
                }
            }
        }
    }
    newFolder?.let { folder ->
        Prompt(if (folder.isGroup) "New Group" else "New Folder", "", "Name", { newFolder = null }, "Create") { name ->
            commit { it.newTabFolder(ids, folder.copy(name = name)) }
        }
    }
    if (remove) {
        val privateMode = model.privateMode
        Confirm(if (privateMode) "Close $label?" else "Archive $label?",
            if (privateMode) "Private tabs cannot be restored." else "You can reopen these tabs from this Space’s Archive.",
            if (privateMode) "Close" else "Archive", { remove = false }) {
            if (model.space.id == origin.id && model.space.members(ids).size == n) model.archiveTabs(ids, "$label archived")
            else model.endSelection()
        }
    }
}

private fun Space.folderPath(folder: Folder): String {
    val names = mutableListOf<String>()
    var parent = folder.parentId
    while (parent != null && names.size < folders.size) {
        val entry = folders.find { it.id == parent } ?: break
        names.add(entry.name)
        parent = entry.parentId
    }
    names.add(if (folder.placement == Placement.Open) "Open Tabs" else "Saved Tabs")
    return names.reversed().joinToString(" › ")
}
