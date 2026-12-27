// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.R
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Layout
import com.pauldavis.crest.web.LocalPages
import kotlinx.coroutines.launch

@Composable
fun Sidebar() {
    val model = browser
    val all = model.session.orderedSpaces
    val current = all.indexOfFirst { it.id == model.space.id }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = current) { all.size }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(all)
    LaunchedEffect(model.space.id, all.map { it.id }) {
        if (!pager.isScrollInProgress && current != pager.currentPage) pager.scrollToPage(current)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val id = latest.getOrNull(page)?.id
            if (id != null && id != model.space.id && !pager.isScrollInProgress) model.showSpace(id)
        }
    }
    val page = all.getOrElse(pager.currentPage) { model.space }
    fun switchTo(space: Space) {
        if (space.id == model.space.id) model.overlay = Overlay.SpaceSwitcher
        else scope.launch {
            if (model.prefs.reduceMotion) pager.scrollToPage(all.indexOf(space))
            else pager.animateScrollToPage(all.indexOf(space), animationSpec = tween(290))
        }
    }
    Box(Modifier.fillMaxSize().wear(page.look)) {
        for (direction in listOf(-1, 1)) {
            all.getOrNull(pager.currentPage + direction)?.let { neighbor ->
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = (pager.currentPageOffsetFraction * direction).coerceIn(0f, 1f)
                }.wear(neighbor.look))
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(if (page.look.isDark) .23f else .03f)))
        Tone(page.look.isDark) {
            Column(Modifier.fillMaxSize().aboveLibrary().safeDrawingPadding()) {
                val selection = model.selection
                val tabletop = LocalWindowPlan.current.layout == Layout.Tabletop
                if (selection != null) SelectionHeader(selection)
                else if (tabletop) TabletopNavigation()
                else {
                    if (LocalPanes.current?.preset?.addressInSidebar == true) SidebarNavigation()
                    SpaceLane(all, page, ::switchTo) { model.overlay = Overlay.SpaceSwitcher }
                }
                HorizontalPager(state = pager, modifier = Modifier.weight(1f), userScrollEnabled = selection == null,
                    key = { all[it].id }) { index ->
                    all.getOrNull(index)?.let { space ->
                        SpaceList(space, Modifier.fillMaxSize())
                    }
                }
                if (selection != null) SelectionBar(selection) else if (!tabletop && LocalPanes.current?.sideControls != true) {
                    SpaceBar(page.look, model.privateMode)
                }
            }
        }
    }
}

@Composable
internal fun SpaceLane(spaces: List<Space>, active: Space, choose: (Space) -> Unit, more: () -> Unit) {
    val model = browser
    val list = rememberLazyListState()
    val dots = model.prefs.spaceDots
    val index = spaces.indexOf(active)
    LaunchedEffect(index) {
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp,
        top = if (LocalWindowPlan.current.wide) 2.dp else 16.dp, bottom = 10.dp)) {
        val count = spaces.size.coerceIn(1, 7)
        val width = (maxWidth - (count - 1).times(5).dp) / count
        LazyRow(Modifier.fillMaxWidth().height(46.dp), state = list, horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            items(spaces, key = { it.id }) { space ->
                val selected = active.id == space.id
                val shape = RoundedCornerShape(11.dp)
                    Box(Modifier.width(width).height(42.dp)
                    .then(if (selected) Modifier.shadow(4.dp, shape).background(
                        if (active.look.isDark) lerp(lerp(rgb(active.look.colors.first()), Ink, .42f), Color.White, model.prefs.sidebarOpacity + .05f)
                        else Color.White.copy(.88f), shape)
                    else Modifier.background(Color.Black.copy(if (active.look.isDark) .15f else .06f), shape))
                    .clip(shape).semantics { contentDescription = space.label + " Space"; this.selected = selected }
                    .combinedClickable(onClick = { choose(space) }, onLongClick = more),
                    contentAlignment = Alignment.Center) {
                    if (dots) Box(Modifier.size(if (selected) 12.dp else 8.dp).background(space.look.accentColor, CircleShape))
                    else SpaceMark(space.look, 22.dp)
                }
            }
        }
    }
}

@Composable
fun SpacePreview(space: Space, close: () -> Unit) {
    val model = browser
    Tone(true, paper = true) {
        Sheet(close, fill = Ink) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Heading("Preview", 24, Modifier.weight(1f))
                    Pill("Done", primary = false, click = close)
                }
                Tone(space.look.isDark) {
                    Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).wear(space.look)
                        .background(Color.Black.copy(if (space.look.isDark) .23f else .03f)).clearAndSetSemantics { }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }) {
                        SpaceLane(model.session.orderedSpaces, space, {}) {}
                        SpaceList(space, Modifier.weight(1f))
                        SpaceBar(space.look, false)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpaceBar(look: Look, privateMode: Boolean) {
    val model = browser
    val base = rgb(look.colors.last())
    val fill = lerp(base, if (look.isDark) Ink else Color.White, if (look.isDark) .34f else .62f).copy(.70f)
    val actions = MaterialTheme.shapes.extraLarge
    val panes = LocalPanes.current
    if (panes != null) {
        ActionSurface(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp), fill = fill) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                WindowSpaceControls(panes, Modifier.weight(1f))
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        FloatingActionButton(onClick = { model.overlay = Overlay.Palette() },
            modifier = Modifier.toolbarContainer(MaterialTheme.shapes.large).onHold { model.overlay = Overlay.New },
            containerColor = fill, contentColor = ink,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 0.dp, pressedElevation = 0.dp,
                focusedElevation = 0.dp, hoveredElevation = 0.dp)) {
            Icon(Icons.Rounded.Add, "New Tab")
        }
        Spacer(Modifier.weight(1f))
        BottomAppBar(Modifier.width(160.dp).height(56.dp).toolbarContainer(actions), containerColor = fill,
            contentColor = ink, contentPadding = PaddingValues(horizontal = 8.dp), windowInsets = WindowInsets(0)) {
            IconButton(onClick = model::switchPrivacy) {
                PrivateGlasses(25.dp, ink, description = if (privateMode) "Exit Private Browsing" else "Private Browsing")
            }
            Glyph(Icons.AutoMirrored.Outlined.LibraryBooks, "Library", longPress = { model.overlay = Overlay.Library(LibraryPage.History) }) {
                model.overlay = Overlay.Library()
            }
            Glyph(Icons.Outlined.Settings, "Settings") { model.overlay = Overlay.Settings() }
        }
    }
}

@Composable
fun TabMark(tab: Tab, size: Dp = 19.dp, practice: Boolean = false) {
    val logo = if (practice) when (tab.title) {
        "Calendar" -> R.drawable.guide_calendar
        "Wikipedia" -> R.drawable.guide_wikipedia
        "Gmail" -> R.drawable.guide_gmail
        "A weekend away" -> R.drawable.guide_alltrails
        "Packing list" -> R.drawable.guide_todoist
        else -> null
    } else null
    when {
        !tab.emoji.isNullOrBlank() -> Text(tab.emoji, fontSize = (size.value * .85f).sp, maxLines = 1)
        logo != null -> Image(painterResource(logo), null, Modifier.size(size))
        tab.kind == Kind.Guide -> Mark(size)
        tab.kind == Kind.Start -> Icon(Icons.Rounded.Flag, null, Modifier.size(size))
        tab.kind == Kind.Settings -> Icon(Icons.Rounded.Settings, null, Modifier.size(size))
        else -> {
            val favicon = LocalFavicons.current[tab.id]
            if (favicon == null) Icon(Icons.Outlined.Language, null, Modifier.size(size))
            else Image(favicon, null, Modifier.size(size).clip(RoundedCornerShape(3.dp)))
        }
    }
}

val LocalFavicons = compositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

@Composable
private fun SpaceList(space: Space, modifier: Modifier) {
    val model = browser
    val selectedId = space.selectedId
    val selectedTabs = model.selection?.takeIf { space.id == model.space.id }
    val currentSpace by rememberUpdatedState(space)
    val rowBounds = remember(space.id) { SidebarDrag { currentSpace } }
    val draggingTab = rowBounds.source?.let { space.tab(it) } != null
    val draggedFolder = space.folders.find { it.id == rowBounds.source }
    fun file(key: String, target: String) = model.editSpace(space.id) { it.drop(key, target) }
    val rows = remember(space.tabs, space.folders, space.splitStyles, selectedId) { visibleRows(space) }
    val pins = space.tabs.filter { it.placement == Placement.Pinned }
    val open = space.tabs.count { it.placement == Placement.Open && it.kind != Kind.Start }
    val cards = LocalPanes.current?.preset == WindowPreset.Cards && selectedTabs == null && !space.privateMode
    val scroll = rememberLazyListState()
    LazyColumn(modifier, state = scroll, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp)) {
        item(key = "pins") {
            if (pins.isNotEmpty()) {
                val tray = if (draggingTab) Modifier.dropTarget(rowBounds, DROP_PINS) else Modifier
                TileGrid(pins, model.prefs.pinColumns.coerceIn(2, 6), modifier = tray) { tab ->
                    val chosen = selectedTabs?.contains(tab.id) ?: (selectedId == tab.id)
                    val gesture = if (selectedTabs != null) Modifier else Modifier.holdRow(tab.id, rowBounds,
                        onDrop = { file(tab.id, it) }, menu = { model.overlay = Overlay.TabActions(tab.id) })
                    Box(Modifier.fillMaxWidth().height(47.dp).then(gesture).clip(RoundedCornerShape(12.dp))
                        .background(if (chosen) Paper.copy(.82f) else ink.copy(.09f))
                        .semantics { contentDescription = tab.label; selected = chosen }
                        .clickable(enabled = selectedTabs == null || tab.kind == Kind.Web, onClick = {
                            if (selectedTabs != null) model.toggleSelection(setOf(tab.id))
                            else if (tab.id == selectedId && tab.root != null && Address.isWeb(tab.root)) model.navigate(tab.root, true)
                            else model.select(tab.id)
                        }),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides if (chosen) Ink else ink) {
                            TabMark(tab, 24.dp)
                            if (selectedTabs != null && chosen) Icon(Icons.Rounded.CheckCircle, null,
                                Modifier.align(Alignment.TopEnd).padding(2.dp).size(16.dp), tint = Blue)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            } else DropZone(rowBounds, DROP_PINS, 42.dp, "Pin Tab", show = !rowBounds.moving || draggingTab)
        }
        if (selectedTabs == null) item(key = "title") {
            Row(Modifier.fillMaxWidth().height(46.dp).padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpaceMark(space.look, 18.dp)
                Row(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClick = {
                    model.overlay = Overlay.SpaceSwitcher
                }, onLongClick = { model.overlay = Overlay.SpaceEditor(space.id) }),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(space.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
                    if (model.prefs.showCount) Foot("  ${space.tabs.count { it.kind != Kind.Start }}")
                }
                SpaceMenuButton(space)
            }
        }
        items(rows, key = { it.key }) { row ->
            val animate = if (model.prefs.reduceMotion) Modifier else Modifier.animateItem()
            when (row) {
                is BoardRow.SplitRow -> SplitHeader(row, space, animate, rowBounds.takeIf { selectedTabs == null })
                is BoardRow.FolderRow -> {
                    val folder = row.folder
                    val gesture = if (selectedTabs != null) Modifier else Modifier.holdRow(folder.id, rowBounds,
                        onDrop = { target ->
                            val position = rowBounds.position
                            model.editSpace(space.id) { it.drop(folder.id, target, position) }
                        }, menu = { model.overlay = Overlay.FolderActions(folder.id) })
                    Row(animate.fillMaxWidth().height(46.dp).padding(start = (row.depth * 18).dp)
                        .then(gesture).clip(RoundedCornerShape(12.dp))
                        .then(if (rowBounds.source == folder.id) Modifier.background(ink.copy(.15f)) else Modifier)
                        .clickable {
                            model.editSpace(space.id) { it.changeFolder(folder.id) { old -> old.copy(expanded = !old.expanded) } }
                        }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        if (folder.emoji != null) Text(folder.emoji) else Icon(
                            if (folder.isGroup) Icons.Rounded.Layers else if (folder.expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder, null,
                            Modifier.size(21.dp), tint = folder.tint?.let(::rgb) ?: if (model.prefs.followAccent) space.look.accentColor else ink)
                        Text(folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Foot(row.tabCount.toString())
                        Icon(if (folder.expanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                    }
                }
                is BoardRow.TabRow -> {
                    val tab = row.tab
                    var lifted by remember { mutableStateOf(false) }
                    val menu = { model.overlay = Overlay.TabActions(tab.id) }
                    val group = row.group
                    val frame = if (group == null) Modifier.padding(start = (row.depth * 18).dp)
                        else Modifier.padding(start = ((row.depth - 1) * 18).dp)
                            .background(splitSurface(group.style), if (row.tail) RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
                                else RectangleShape)
                            .padding(start = 18.dp, end = 4.dp, bottom = if (row.tail) 5.dp else 2.dp)
                    if (selectedTabs != null) {
                        SelectionRow(tab, tab.id in selectedTabs, animate.then(frame)) { model.toggleSelection(setOf(tab.id)) }
                    } else {
                        val modifier = animate.then(frame)
                            .holdRow(tab.id, rowBounds, onLift = { lifted = it },
                                onDrop = { file(tab.id, it) }, menu = menu)
                        if (cards && tab.placement == Placement.Open) {
                            val pool = LocalPages.current
                            val preview = pool.get(tab.id)?.takeIf {
                                !it.destroyed && !it.loading && !it.isolated && !it.transient && it.spaceId == space.id &&
                                    it.profile == pool.profileName(space) && it.displayedUrl(tab) == tab.url
                            }?.preview
                            Column(modifier.padding(vertical = 4.dp).clip(MaterialTheme.shapes.large)
                                .background(ink.copy(.08f)).clickable { model.select(tab.id) }) {
                                Box(Modifier.fillMaxWidth().height(116.dp), contentAlignment = Alignment.Center) {
                                    if (preview == null) TabMark(tab, 32.dp)
                                    else Image(preview, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter,
                                        contentScale = ContentScale.Crop)
                                }
                                BrowserRow(tab, tab.id == selectedId || lifted, grouped = row.group != null,
                                    click = { model.select(tab.id) }, close = { model.close(tab.id, unload = true) })
                            }
                        } else BrowserRow(tab, tab.id == selectedId || lifted, modifier, grouped = row.group != null,
                            click = { model.select(tab.id) }, close = { model.close(tab.id, unload = true) })
                    }
                }
                BoardRow.Divider -> when {
                    selectedTabs != null -> HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), color = ink.copy(.15f))
                    draggingTab -> DropZone(rowBounds, DROP_SAVED, 62.dp, "Save Tab")
                    draggedFolder?.placement == Placement.Saved -> DropZone(rowBounds, DROP_SAVED, 62.dp, "Move to Saved Tabs")
                    else -> ArchiveLine(open > 0, { model.clean(false) }, { model.clean(true) })
                }
                BoardRow.New -> if (selectedTabs == null) {
                    if (rowBounds.moving && draggedFolder?.placement != Placement.Saved)
                        DropZone(rowBounds, DROP_OPEN, 46.dp, "Move to Open Tabs")
                    else NewTabRow { model.overlay = Overlay.Palette() }
                }
            }
        }
    }
}

@Composable
fun BrowserRow(tab: Tab, selected: Boolean, modifier: Modifier = Modifier, practice: Boolean = false, grouped: Boolean = false,
               click: () -> Unit, longPress: (() -> Unit)? = null, close: () -> Unit) {
    val prefs = browser.prefs
    val shape = RoundedCornerShape(13.dp)
    val highlighted = selected && !practice
    val fill = when {
        highlighted -> prefs.customHighlight?.let(::rgb) ?: Paper.copy(if (dark) .80f else .96f)
        selected -> ink.copy(.035f)
        else -> Color.Transparent
    }
    val foreground = if (highlighted) (if (fill.luminance() < .28f) Color.White else Ink) else ink
    val action = if (longPress == null) Modifier.clickable(onClick = click)
        else Modifier.combinedClickable(onClick = click, onLongClick = longPress)
    CompositionLocalProvider(LocalContentColor provides foreground) {
        Row(modifier.fillMaxWidth().height(if (prefs.compactTabs) 39.dp else 44.dp).clip(shape).background(fill)
            .semantics { this.selected = selected }.then(action).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.alpha(if (tab.asleep) .5f else 1f)) { TabMark(tab, 18.dp, practice) }
            Text(tab.label, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (tab.asleep) secondary else foreground)
            if (tab.keepLoaded) Icon(Icons.Outlined.Lock, "Keep Loaded", Modifier.size(15.dp))
            if (!grouped && tab.splitId != null) Icon(Icons.Outlined.ViewWeek, "Split View", Modifier.size(18.dp))
            if ((prefs.showClose || practice) && !tab.asleep) {
                val saved = tab.placement != Placement.Open
                Glyph(if (saved) Icons.Rounded.Remove else Icons.Rounded.Close,
                    (if (saved) "Unload " else "Close ") + tab.label, glyph = 18.dp, click = close)
            }
        }
    }
}

@Composable
fun NewTabRow(click: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = click)
        .padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), tint = secondary)
        Text("New Tab", fontSize = 16.sp, color = secondary)
    }
}

@Composable
fun ArchiveLine(enabled: Boolean, clear: () -> Unit, all: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), thickness = Dp.Hairline, color = ink.copy(.14f))
        Row(Modifier.height(44.dp).clip(CircleShape)
            .combinedClickable(enabled = enabled, role = Role.Button, onClick = clear, onLongClick = all)
            .alpha(if (enabled) .65f else .30f).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Inventory2, "Clear Other Tabs", Modifier.size(14.dp))
            Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(15.dp))
        }
    }
}
