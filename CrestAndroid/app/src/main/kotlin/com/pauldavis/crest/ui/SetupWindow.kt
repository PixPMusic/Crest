// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Tab

/** The wide first-run preview edits the same draft as the steps, with pages kept unloaded.
 * Switching between preview Spaces never navigates away from setup. */
@Composable
internal fun SetupWindow(space: Space, choose: (Space) -> Unit) {
    val model = browser
    val spaces = model.session.orderedSpaces
    val shape = RoundedCornerShape(22.dp)
    var editing by rememberSaveable(space.id) { mutableStateOf<String?>(null) }
    var input by rememberSaveable(space.id) { mutableStateOf("") }
    fun edit(mode: String?) { input = ""; editing = mode }
    fun submit() {
        val value = input.trim()
        if (value.isEmpty()) return
        if (editing == "folder") model.editSpace(space.id) {
            it.copy(folders = it.folders + Folder(name = value))
        } else {
            val address = Address.fromInput(value, space.engine ?: model.prefs.engine) ?: return
            model.editSpace(space.id) { it.add(Tab.web(address)) }
        }
        edit(null)
    }
    Tone(space.look.isDark) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().shadow(12.dp, shape).clip(shape)
            .wear(space.look).background(Color.Black.copy(if (space.look.isDark) .23f else .03f))
            .border(1.dp, ink.copy(.14f), shape).semantics { paneTitle = "Space preview" }) {
            SpaceLane(spaces, space, choose) {
                choose(spaces[(spaces.indexOf(space) + 1) % spaces.size])
            }
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SpaceMark(space.look, 21.dp)
                Text(space.label, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Glyph(Icons.Rounded.CreateNewFolder, "Add a folder") { edit("folder") }
                Glyph(Icons.Rounded.Add, "Add a tab") { edit("tab") }
            }
            if (editing != null) {
                val folder = editing == "folder"
                Surface(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), shape = MaterialTheme.shapes.large,
                    color = formColor, contentColor = ink) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InlineField(input, if (folder) "Folder name" else "Search or enter website", Modifier.weight(1f),
                            keyboard = if (folder) KeyboardType.Text else KeyboardType.Uri, done = ::submit) {
                            input = it.take(if (folder) 120 else 2048)
                        }
                        Glyph(Icons.Rounded.Close, "Cancel") { edit(null) }
                        Glyph(Icons.Rounded.Check, "Add", enabled = input.isNotBlank(), click = ::submit)
                    }
                }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                val pinned = space.tabs.filter { it.placement == Placement.Pinned }
                if (pinned.isNotEmpty()) item {
                    TileGrid(pinned, model.prefs.pinColumns.coerceIn(2, 6)) { tab ->
                        Box(Modifier.fillMaxWidth().height(48.dp).background(ink.copy(.13f), MaterialTheme.shapes.medium)
                            .semantics { contentDescription = tab.label }.clickable {
                                model.editSpace(space.id) { it.select(tab.id) }
                            }, contentAlignment = Alignment.Center) { TabMark(tab, 22.dp) }
                    }
                }
                items(visibleRows(space), key = { it.key }) { row ->
                    when (row) {
                        is BoardRow.SplitRow -> SplitHeader(row, space)
                        is BoardRow.FolderRow -> {
                            val folder = row.folder
                            Row(Modifier.fillMaxWidth().height(44.dp).clickable {
                                model.editSpace(space.id) { it.changeFolder(folder.id) { f -> f.copy(expanded = !f.expanded) } }
                            }.padding(start = (12 + row.depth * 18).dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (folder.expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder, null,
                                    Modifier.size(20.dp), tint = space.look.accentColor)
                                Text(folder.name, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        is BoardRow.TabRow -> BrowserRow(row.tab, row.tab.id == space.selectedId,
                            Modifier.padding(start = (row.depth * 18).dp), click = { model.editSpace(space.id) { it.select(row.tab.id) } },
                            close = { model.editSpace(space.id) { it.remove(setOf(row.tab.id), archiveTabs = model.session.onboarded) } })
                        BoardRow.Divider -> HorizontalDivider(Modifier.padding(vertical = 16.dp), color = ink.copy(.14f))
                        BoardRow.New -> NewTabRow { edit("tab") }
                    }
                }
            }
            val stacked = LocalWindowPlan.current.crease?.vertical == false
            Surface(Modifier.padding(if (stacked) 6.dp else 12.dp), color = ink.copy(.09f), contentColor = ink, shape = MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(if (stacked) 8.dp else 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Visibility, null)
                    Column {
                        if (!stacked) Text("Preview", style = MaterialTheme.typography.titleSmall)
                        Foot("Tabs and folders added here stay in this Space. Pages load when opened.")
                    }
                }
            }
        }
    }
}
