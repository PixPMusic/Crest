// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Tab

private val lessons = listOf(
    "Pin everyday apps" to "Touch and hold Gmail, then choose Pin Tab. Pinned tabs stay at the top for your everyday apps.",
    "Save a tab" to "Saved tabs stay above the line until you delete them. The minus button unloads a saved tab while keeping it in your sidebar.",
    "Organize with folders" to "Folders hold tabs and other folders. Add Weekends, then nest Ideas inside it. Folders also work below the line with open tabs.",
    "Clear open tabs" to "Tabs below the line close automatically on your Space’s cleanup schedule. Clear archives all but the tab you’re on, and Clear All Tabs in the Space’s ••• menu archives every one. Pinned and saved tabs stay."
)
private fun practiceSpace(): Space {
    val tabs = listOf(
        Tab.web("https://calendar.google.com", "Calendar").copy(placement = Placement.Pinned),
        Tab.web("https://wikipedia.org", "Wikipedia").copy(placement = Placement.Saved),
        Tab.web("https://mail.google.com", "Gmail"),
        Tab.web("https://www.alltrails.com", "A weekend away"),
        Tab.web("https://todoist.com", "Packing list")
    )
    return Space(name = "Practice", tabs = tabs, selectedId = tabs[2].id)
}

@Composable
fun GettingStarted(bottomBar: Boolean) {
    var lesson by rememberSaveable { mutableIntStateOf(0) }
    var practice by remember { mutableStateOf(practiceSpace()) }
    fun reset() { lesson = 0; practice = practiceSpace() }
    fun place(title: String, section: Placement) {
        val tab = practice.tabs.find { it.title == title } ?: practiceSpace().tabs.first { it.title == title }
        practice = practice.add(tab, select = false).place(tab.id, section)
    }
    fun addFolder(nested: Boolean) {
        val weekend = practice.folders.firstOrNull { it.name == "Weekends" } ?: Folder(name = "Weekends")
        var folders = (practice.folders + weekend).distinctBy { it.id }.map { if (it.id == weekend.id) it.copy(expanded = true) else it }
        if (nested && folders.none { it.name == "Ideas" }) folders += Folder(name = "Ideas", parentId = weekend.id)
        practice = practice.copy(folders = folders)
    }
    val card = if (dark) Charcoal else Paper
    Column(Modifier.fillMaxSize().background(if (dark) Cinder else Cream).verticalScroll(rememberScrollState())
        .wrapContentWidth().widthIn(max = 980.dp).fillMaxWidth().padding(20.dp).padding(bottom = if (bottomBar) 76.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mark(24.dp)
            Text("Getting Started", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Glyph(Icons.Rounded.RestartAlt, "Reset practice", glyph = 20.dp, tint = activeColor, click = ::reset)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            @Composable
            fun lessonPanel(modifier: Modifier) {
                Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tabs & folders", color = secondary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Foot("${lesson + 1} / 4")
                    }
                    Heading(lessons[lesson].first, 28)
                    Foot(lessons[lesson].second, size = 15)
                    when (lesson) {
                        0 -> Pill("Pin Gmail", icon = Icons.Rounded.PushPin) { place("Gmail", Placement.Pinned) }
                        1 -> Pill("Save A weekend away", icon = Icons.Outlined.BookmarkBorder) { place("A weekend away", Placement.Saved) }
                        2 -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill("Add folder", icon = Icons.Rounded.CreateNewFolder) { addFolder(false) }
                            Pill("Nest a folder", primary = false, icon = Icons.Rounded.Folder) { addFolder(true) }
                        }
                        3 -> Pill("Clear Other Tabs", icon = Icons.Outlined.Inventory2) { practice = practice.clear(true) }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (lesson > 0) TextButton({ lesson-- }) { Text("Previous", fontSize = 15.sp) }
                        Spacer(Modifier.weight(1f))
                        TextButton({ if (lesson == 3) reset() else lesson++ }, contentPadding = PaddingValues(0.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (lesson == 3) "Practice again" else "Next", fontSize = 15.sp)
                        }
                    }
                }
            }
            if (maxWidth >= 660.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    lessonPanel(Modifier.width(300.dp))
                    Practice(practice, card, { practice = it }, { addFolder(false) },
                        Modifier.widthIn(max = 380.dp).height(510.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    lessonPanel(Modifier.fillMaxWidth())
                    Practice(practice, card, { practice = it }, { addFolder(false) }, Modifier.height(470.dp))
                }
            }
        }
        Foot("Practice uses an example Space. Your tabs are unchanged.")
        Foot("This guide stays in your Saved tabs.")
        Row(Modifier.fillMaxWidth().background(card, RoundedCornerShape(16.dp)).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.SwipeUp, null, tint = Coral)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Return to your tabs", fontWeight = FontWeight.SemiBold)
                Foot(when {
                    LocalWindowPlan.current.wide -> "Select a tab or open a new one to start browsing."
                    BarPiece.Tabs !in browser.prefs.compactBar.pieces -> "Swipe up on the URL bar to return to your Space."
                    else -> "Swipe up on the URL bar or tap the tabs button to return to your Space."
                }, size = 15)
                Icon(Icons.Outlined.FilterNone, null)
            }
        }
    }
}

@Composable
private fun Practice(space: Space, fill: Color, update: (Space) -> Unit, addFolder: () -> Unit,
                     modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf<String?>(null) }
    fun newTab() = update(space.add(Tab(title = "Example tab")))
    val shape = RoundedCornerShape(20.dp)
    @Composable
    fun options(tab: Tab) {
        DropdownMenu(menu == tab.id, onDismissRequest = { menu = null }) {
            listOf("Pin Tab" to Placement.Pinned, "Save Tab" to Placement.Saved, "Move to Open Tabs" to Placement.Open).forEach { (title, target) ->
                if (target != tab.placement) DropdownMenuItem({ Text(title) }, {
                    update(space.place(tab.id, target)); menu = null
                })
            }
            DropdownMenuItem({ Text("Close Tab") }, { update(space.remove(setOf(tab.id))); menu = null })
        }
    }
    @Composable
    fun entry(tab: Tab) {
        Box {
            BrowserRow(tab, space.selectedId == tab.id, practice = true,
                click = { update(space.select(tab.id)) }, longPress = { menu = tab.id }) {
                update(if (tab.placement == Placement.Open) space.remove(setOf(tab.id))
                    else space.changeTab(tab.id) { it.copy(asleep = true) })
            }
            options(tab)
        }
    }
    Column(modifier.fillMaxWidth().clip(shape).background(fill)
        .border(1.dp, if (dark) Color.White.copy(.18f) else Color(0xffeadfc6), shape)
        .verticalScroll(rememberScrollState()).padding(8.dp)) {
        Row(Modifier.padding(start = 10.dp, top = 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            SpaceMark(space.look, 23.dp)
            Column(Modifier.weight(1f)) {
                Text("Practice", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)
                Foot("Your example Space", size = 10)
            }
            Box {
                Glyph(Icons.Rounded.MoreHoriz, "Practice Space actions", tint = activeColor) { menu = "actions" }
                DropdownMenu(menu == "actions", onDismissRequest = { menu = null }) {
                    DropdownMenuItem({ Text("New Tab") }, { newTab(); menu = null })
                    DropdownMenuItem({ Text("New Folder") }, { addFolder(); menu = null })
                    DropdownMenuItem({ Text("Clear Other Tabs") }, { update(space.clear(true)); menu = null })
                    DropdownMenuItem({ Text("Clear All Tabs") }, { update(space.clear(false)); menu = null })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val pins = space.tabs.filter { it.placement == Placement.Pinned }
        if (pins.isNotEmpty()) {
            TileGrid(pins, pins.size.coerceAtMost(4)) { tab ->
                Box(Modifier.fillMaxWidth().height(47.dp).clip(RoundedCornerShape(12.dp)).background(ink.copy(.035f))
                    .semantics { contentDescription = tab.label }
                    .combinedClickable(onClick = { update(space.select(tab.id)) }, onLongClick = { menu = tab.id }),
                    contentAlignment = Alignment.Center) {
                    TabMark(tab, 19.dp, true)
                    options(tab)
                }
            }
        }
        Foot("Saved", Modifier.padding(horizontal = 14.dp, vertical = 11.dp), size = 12)
        space.folders.forEach { folder ->
            if (folder.parentId == null || space.folders.any { it.id == folder.parentId && it.expanded }) {
                Row(Modifier.padding(start = if (folder.parentId == null) 12.dp else 36.dp)
                    .fillMaxWidth().height(44.dp).clickable {
                        update(space.changeFolder(folder.id) { it.copy(expanded = !it.expanded) })
                    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(if (folder.expanded) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, null)
                    Text(folder.name)
                }
            }
        }
        space.tabs.filter { it.placement == Placement.Saved }.forEach { entry(it) }
        ArchiveLine(space.tabs.any { it.placement == Placement.Open }, { update(space.clear(true)) }, { update(space.clear(false)) })
        NewTabRow(::newTab)
        space.tabs.filter { it.placement == Placement.Open }.forEach { entry(it) }
    }
}
