// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.pauldavis.crest.ui

import android.app.DownloadManager
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.pauldavis.crest.model.Layout
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

private data class Entry(val page: LibraryPage, val label: String, val url: String, val timestamp: Long,
                         val closed: Archived? = null, val visit: Visit? = null, val file: Download? = null) {
    val date: LocalDate get() = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
    fun matches(filter: String, today: LocalDate, status: String?): Boolean = when (filter) {
        "Today" -> date == today
        "Yesterday" -> date == today.minusDays(1)
        "Past Week" -> date > today.minusWeeks(1)
        "Past Month" -> date > today.minusMonths(1)
        "Visited Once" -> visit?.count == 1
        "Repeated Visits" -> (visit?.count ?: 0) > 1
        "5+ Visits" -> (visit?.count ?: 0) >= 5
        "Closed", "Automatic", "Cleared" -> closed?.reason == filter
        "Finished", "In Progress", "Needs Attention" -> filter == status
        else -> true
    }
}

private val emptyLibrary = mapOf(
    LibraryPage.All to ("Nothing Here Yet" to "Pages you visit, tabs you close and files you download in this Space appear here."),
    LibraryPage.History to ("No History" to "Completed visits from this Space appear here and remain separate from every other Space."),
    LibraryPage.Archive to ("No Archived Tabs" to "Closed and automatically cleaned tabs from this Space appear here."),
    LibraryPage.Downloads to ("No Downloads" to "Downloads from this Space appear here.")
)

@Composable
fun Library(initial: LibraryPage) {
    val model = browser
    val space = model.space
    val profile = model.profile
    val context = LocalContext.current
    var section by rememberSaveable(initial) { mutableStateOf(initial) }
    val scope = rememberCoroutineScope()
    var openFilters by remember { mutableStateOf(false) }
    val queries = remember { mutableStateMapOf<LibraryPage, String>() }
    val filters = remember { mutableStateMapOf<LibraryPage, String>() }
    var confirm by remember { mutableStateOf(false) }
    val filter = filters[section] ?: "All"
    val query = queries[section].orEmpty()
    val grid = model.prefs.libraryGrid
    val today = LocalDate.now()
    val name = if (section == LibraryPage.All) "Library" else section.name
    val window = LocalWindowInfo.current
    val height = with(LocalDensity.current) { window.containerSize.height.toDp() }
    val plan = LocalWindowPlan.current
    val top = LocalLibraryTop.current
    DisposableEffect(top) { onDispose { top?.floatValue = Float.MAX_VALUE } }
    val compact = height < 650.dp || plan.layout == Layout.Tabletop
    val sheet = key(compact) { rememberModalBottomSheetState(skipPartiallyExpanded = compact) }
    val expanded = sheet.targetValue == SheetValue.Expanded
    val densityForSheet = LocalDensity.current.density
    val base = rgb(space.look.colors.last())
    val tinted = lerp(MaterialTheme.colorScheme.surfaceContainerLow, base, if (dark) .2f else .36f)
    val overSpace = plan.separated || (!plan.wide && !model.visiblePage)
    val fill = if (overSpace) tinted.copy(if (dark) .76f else .68f) else tinted.copy(.96f)
    val shade = if (dark) Color.White.copy(.075f) else Ink.copy(.075f)
    val states by produceState<Map<Long, String>>(emptyMap(), profile.downloads) {
        if (profile.downloads.isEmpty()) return@produceState
        val manager = context.getSystemService(DownloadManager::class.java)
        do {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val query = DownloadManager.Query().setFilterById(*profile.downloads.map { it.number }.toLongArray())
                    manager.query(query).use { cursor -> buildMap {
                        val id = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                        val status = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                        while (cursor.moveToNext()) put(cursor.getLong(id), when (cursor.getInt(status)) {
                            DownloadManager.STATUS_SUCCESSFUL -> "Finished"
                            DownloadManager.STATUS_FAILED, DownloadManager.STATUS_PAUSED -> "Needs Attention"
                            else -> "In Progress"
                        })
                    } }
                }.getOrDefault(emptyMap())
            }
            if ("In Progress" !in value.values) break
            delay(1200)
        } while (isActive)
    }
    val records = remember(space.archive, profile.history, profile.downloads, states, section, query, filter) {
        buildList {
            val archivedUrls = space.archive.mapTo(hashSetOf()) { it.tab.url }
            if (section == LibraryPage.All || section == LibraryPage.Archive)
                space.archive.forEach { add(Entry(LibraryPage.Archive, it.tab.label, it.tab.url, it.closed, closed = it)) }
            if (section == LibraryPage.All || section == LibraryPage.History)
                profile.history.filter { section == LibraryPage.History || it.url !in archivedUrls }.forEach {
                    add(Entry(LibraryPage.History, it.title, it.url, it.time, visit = it))
                }
            if (section == LibraryPage.All || section == LibraryPage.Downloads)
                profile.downloads.forEach { add(Entry(LibraryPage.Downloads, it.filename, it.url, it.time, file = it)) }
        }.filter { (it.label.contains(query, true) || it.url.contains(query, true)) &&
            it.matches(filter, today, states[it.file?.number]) }.sortedByDescending { it.timestamp }
    }
    val clearable = records.mapNotNull { it.visit?.url }.toSet()
    val list = rememberLazyListState()
    LaunchedEffect(section, filter, query) { list.scrollToItem(0) }
    MaterialSheet(model::dismiss, fill = fill, state = sheet) {
        val bars = WindowInsets.navigationBars.union(WindowInsets.ime)
        // Keep search pinned to the visible part of Material's draggable sheet. The outer box
        // has a constant measured height, so the standard half and full anchors stay stable.
        Box(Modifier.fillMaxWidth().fillMaxHeight(.94f).onGloballyPositioned {
            top?.floatValue = it.positionInWindow().y - 24f * densityForSheet
        }) {
        Column(Modifier.fillMaxWidth().layout { measurable, constraints ->
            val offset = runCatching { sheet.requireOffset().toInt() }.getOrDefault(window.containerSize.height / 2)
            val available = window.containerSize.height - offset - 24.dp.roundToPx() - bars.getBottom(this)
            val height = available.coerceIn(minOf(250.dp.roundToPx(), constraints.maxHeight), constraints.maxHeight)
            val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(child.width, child.height) { child.placeRelative(0, 0) }
        }.padding(horizontal = 14.dp)) {
            Header(space.label + " Library", model::dismiss,
                back = null, end = { TextButton(model::dismiss, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Text("Done", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                } }, start = if (compact) null else { {
                    Glyph(if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        if (expanded) "Collapse Library" else "Expand Library") {
                        scope.launch { if (expanded) sheet.partialExpand() else sheet.expand() }
                    }
                } })
            if (!compact) {
                Surface({ model.overlay = Overlay.Settings() }, Modifier.fillMaxWidth(), color = shade,
                    contentColor = ink, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Outlined.Settings, null, Modifier.size(20.dp))
                        Text("Settings", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Rounded.NorthEast, null, Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                LibraryPage.entries.forEachIndexed { index, page ->
                    SegmentedButton(page == section, { section = page },
                        shape = SegmentedButtonDefaults.itemShape(index, LibraryPage.entries.size),
                        modifier = Modifier.weight(when (page) { LibraryPage.All -> .68f; LibraryPage.Downloads -> 1.35f; else -> 1f }),
                        icon = {}, contentPadding = PaddingValues(horizontal = 3.dp, vertical = 7.dp),
                        colors = SegmentedButtonDefaults.colors(inactiveContainerColor = Color.Transparent,
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(page.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton({ openFilters = true }, colors = ButtonDefaults.textButtonColors(contentColor = ink), contentPadding = PaddingValues(horizontal = 5.dp)) {
                        Text(if (filter == "All") "Filters" else filter, color = ink, fontSize = 15.sp)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(18.dp), tint = ink)
                    }
                    DropdownMenu(openFilters, { openFilters = false }) {
                        val options = when (section) {
                            LibraryPage.History -> listOf("Today","Yesterday","Past Week","Past Month","Visited Once","Repeated Visits","5+ Visits")
                            LibraryPage.Archive -> listOf("Closed","Cleared","Automatic")
                            LibraryPage.Downloads -> listOf("In Progress","Finished","Needs Attention")
                            LibraryPage.All -> listOf("Today","Yesterday","Past Week","Past Month")
                        }
                        (listOf("All") + options).forEach { label ->
                            DropdownMenuItem({ Text(label) }, { filters[section] = label; openFilters = false },
                                trailingIcon = { if (filter == label) Icon(Icons.Rounded.Check, null) })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (clearable.isNotEmpty()) TextButton({ confirm = true }, colors = ButtonDefaults.textButtonColors(contentColor = ink)) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), tint = secondary)
                    Text("  Clear ${clearable.size}", color = secondary)
                }
                Glyph(if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Outlined.GridView,
                    if (grid) "Show as List" else "Show as Grid", glyph = 18.dp) {
                    model.preferences { it.copy(libraryGrid = !grid) }
                }
            }
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (records.isEmpty()) item {
                    val empty = emptyLibrary.getValue(section)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Heading(if (query.isNotEmpty() || filter != "All") "No Results" else empty.first, 22)
                        Foot(if (query.isNotEmpty() || filter != "All") "Try another search or filter." else empty.second,
                            size = 17, align = TextAlign.Center)
                    }
                }
                records.groupBy { it.date }.forEach { (date, items) ->
                    item {
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Heading(when (date) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } }, 17)
                            Text(date.format(DateTimeFormatter.ofPattern("MMM d")).uppercase(), color = secondary,
                                fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp)
                        }
                    }
                    items(items.chunked(if (grid) 2 else 1)) { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { entry ->
                                Box(Modifier.weight(1f)) {
                                    LibraryItem(entry, grid, states[entry.file?.number])
                                }
                            }
                            if (grid && pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            SearchField(query, "Search ${space.label} $name",
                Modifier.padding(horizontal = 5.dp, vertical = 10.dp).onFocusChanged {
                    if (it.hasFocus && !expanded) scope.launch { sheet.expand() }
                }, fill = if (dark) Color.White.copy(.13f) else Color.White.copy(.68f)) {
                queries[section] = it
            }
        }
        }
    }
    if (confirm) Confirm("Clear History?", "Remove ${clearable.size} matching visits from ${space.label} and its shared history?",
        "Clear", { confirm = false }) {
        model.editSpace(profile.id) { it.copy(history = it.history.filterNot { h -> h.url in clearable }) }
        confirm = false
    }
}

@Composable
private fun LibraryItem(item: Entry, grid: Boolean, status: String?) {
    val model = browser
    val context = LocalContext.current
    var menu by remember(item) { mutableStateOf(false) }
    fun open() {
        when {
            item.closed != null -> {
                model.editSpace { it.restore(item.closed.tab.id) }
                model.select(item.closed.tab.id)
            }
            item.file != null -> context.openDownload(item.file, model)
            else -> model.navigate(item.url)
        }
    }
    fun remove() {
        when {
            item.closed != null -> model.editSpace { it.copy(archive = it.archive - item.closed) }
            item.file != null -> model.editSpace(model.profile.id) { it.copy(downloads = it.downloads - item.file) }
            else -> model.editSpace(model.profile.id) { it.copy(history = it.history.filterNot { h -> h.url == item.url }) }
        }
        menu = false
    }
    val icon = when (item.page) {
        LibraryPage.Downloads -> Icons.Outlined.FileDownload
        LibraryPage.Archive -> Icons.Outlined.Inventory2
        else -> Icons.Outlined.Language
    }
    val shape = RoundedCornerShape(12.dp)
    Box {
        Row(Modifier.fillMaxWidth().heightIn(min = if (grid) 92.dp else 46.dp).clip(shape)
            .background(if (grid) formColor.copy(.48f) else Color.Transparent)
            .combinedClickable(onClick = ::open, onLongClick = { menu = true }).padding(if (grid) 10.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = secondary)
            Column(Modifier.weight(1f)) {
                Text(item.label, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = if (grid) 2 else 1,
                    lineHeight = 19.sp, overflow = TextOverflow.Ellipsis)
                Text(status ?: Address.display(item.url), fontSize = 12.sp, lineHeight = 15.sp, color = secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!grid) Icon(Icons.Rounded.NorthEast, null, Modifier.size(18.dp), tint = ink.copy(.38f))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(if (item.closed != null) "Restore Tab" else "Open") }, { menu = false; open() })
            DropdownMenuItem({ Text("Copy Link URL") }, { menu = false; context.copyAddress(model, item.url) })
            if (item.file != null && status == "Needs Attention") DropdownMenuItem({ Text("Retry") }, {
                model.overlay = Overlay.DownloadRequest(item.url, item.label, null)
            })
            if (item.file != null && status == "In Progress") DropdownMenuItem({ Text("Cancel Download") }, {
                context.getSystemService(DownloadManager::class.java).remove(item.file.number)
                remove()
            })
            DropdownMenuItem({ Text("Remove Record", color = MaterialTheme.colorScheme.error) }, ::remove)
        }
    }
}
