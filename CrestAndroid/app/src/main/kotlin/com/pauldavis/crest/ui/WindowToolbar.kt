// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pauldavis.crest.LibraryPage
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.Layout
import com.pauldavis.crest.web.LocalPages
import com.pauldavis.crest.web.LivePage

@Composable
internal fun SpaceSwitcherButton() {
    val model = browser
    IconButton(onClick = { model.overlay = Overlay.SpaceSwitcher }, modifier = Modifier.semantics {
        contentDescription = "Spaces"
    }) { SpaceMark(model.space.look, 23.dp) }
}

@Composable
private fun selectedWebPage(): LivePage? {
    val model = browser
    val pool = LocalPages.current
    return pool.current?.takeIf {
        model.visiblePage && !it.destroyed && !it.transient && model.tab?.asleep == false &&
            it.spaceId == model.space.id && it.profile == pool.profileName(model.space)
    }
}

@Composable
internal fun WindowSpaceControls(panes: PaneActions, modifier: Modifier = Modifier) {
    val model = browser
    val showSplit = panes.fixed && model.tab?.splitId != null && LocalWindowPlan.current.layout == Layout.Book
    Glyph(when {
        showSplit -> Icons.Outlined.ViewWeek
        panes.fixed -> Icons.Rounded.GridView
        else -> Icons.AutoMirrored.Outlined.ViewSidebar
    }, when {
        showSplit -> "Show both pages"
        panes.fixed -> "Spaces"
        panes.visible -> "Hide sidebar"
        else -> "Show sidebar"
    }, modifier, click = panes.toggle)
    Glyph(Icons.Rounded.Add, "New Tab", modifier, longPress = { model.overlay = Overlay.New }) {
        model.overlay = Overlay.Palette()
    }
    IconButton(onClick = model::switchPrivacy, modifier = modifier) {
        PrivateGlasses(25.dp, ink, description = if (model.privateMode) "Exit Private Browsing" else "Private Browsing")
    }
    Glyph(Icons.AutoMirrored.Outlined.LibraryBooks, "Library", modifier,
        longPress = { model.overlay = Overlay.Library(LibraryPage.History) }) { model.overlay = Overlay.Library() }
    Glyph(Icons.Outlined.Settings, "Settings", modifier) { model.overlay = Overlay.Settings() }
}

@Composable
private fun WindowPageControls(live: LivePage?) {
    val model = browser
    HistoryButtons(live, fixed = true)
    ReloadButton(live)
    Glyph(Icons.Outlined.MoreHoriz, "Page Actions", enabled = live != null,
        longPress = { model.overlay = Overlay.Site }) { model.overlay = Overlay.PageActions }
}

internal val controlRailWidth = 72.dp

@Composable
internal fun WindowControlRail(panes: PaneActions, modifier: Modifier) {
    val model = browser
    val live = selectedWebPage()
    Tone(model.space.look.isDark) {
        BoxWithConstraints(modifier.width(controlRailWidth).fillMaxHeight().padding(vertical = 8.dp)) {
            val available = maxHeight
            // Keep both groups reachable on short displays and with the keyboard up.
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = available),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                ActionSurface(fill = ink.copy(.13f), shape = CircleShape) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { WindowPageControls(live) }
                }
                Spacer(Modifier.height(12.dp))
                ActionSurface(fill = ink.copy(.13f), shape = CircleShape) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { WindowSpaceControls(panes) }
                }
            }
        }
    }
}

@Composable
internal fun SidebarNavigation() {
    val model = browser
    val live = selectedWebPage()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 10.dp)) {
        if (LocalPanes.current?.sideControls != true) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) { WindowPageControls(live) }
        }
        AddressField(model.visibleTab, live, Modifier.fillMaxWidth(), sidebar = true)
    }
}

// MobileFoldedControlsRow keeps the page above the hinge free of controls.
@Composable
internal fun TabletopNavigation() {
    val model = browser
    val live = selectedWebPage()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
        val room = maxWidth
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (room >= 420.dp) HistoryButtons(live, forward = room >= 540.dp, fixed = true)
            AddressField(model.visibleTab, live, Modifier.weight(1f), reload = room >= 400.dp)
            Glyph(Icons.Rounded.Add, "New Tab", longPress = { model.overlay = Overlay.New }) { model.overlay = Overlay.Palette() }
            if (room >= 480.dp) SpaceSwitcherButton()
            IconButton(onClick = model::switchPrivacy) {
                PrivateGlasses(25.dp, ink, description = if (model.privateMode) "Exit Private Browsing" else "Private Browsing")
            }
            Glyph(Icons.AutoMirrored.Outlined.LibraryBooks, "Library") { model.overlay = Overlay.Library() }
            Glyph(Icons.Outlined.Settings, "Settings") { model.overlay = Overlay.Settings() }
        }
    }
}

@Composable
internal fun WindowToolbar(panes: PaneActions) {
    val model = browser
    val context = LocalContext.current
    val live = selectedWebPage()
    val tab = model.visibleTab
    val strip = panes.preset == WindowPreset.TabStrip
    Tone(model.space.look.isDark) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val room = maxWidth
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!panes.visible && !panes.fixed) {
                        Glyph(Icons.AutoMirrored.Outlined.ViewSidebar, "Show sidebar", click = panes.toggle)
                    }
                    if (room >= 300.dp) HistoryButtons(live, forward = room >= 390.dp, fixed = true)
                    if (room >= 340.dp) ReloadButton(live)
                    AddressField(tab, live, Modifier.weight(1f), reload = room < 340.dp)
                    if (room >= 440.dp) Glyph(Icons.Outlined.Share, "Share", enabled = live != null) {
                        if (live != null && tab != null) context.shareAddress(model, live.displayedUrl(tab), tab.label)
                    }
                    if (strip || panes.preset == WindowPreset.Icons) {
                        Glyph(Icons.AutoMirrored.Outlined.LibraryBooks, "Library") { model.overlay = Overlay.Library() }
                        if (strip) SpaceSwitcherButton()
                    }
                    if (panes.preset == WindowPreset.BottomBar || panes.preset == WindowPreset.Icons) {
                        Glyph(Icons.Rounded.Add, "New Tab") { model.overlay = Overlay.Palette() }
                    }
                }
                if (strip) Row(verticalAlignment = Alignment.CenterVertically) {
                    WindowTabs(Modifier.weight(1f), rail = false)
                    Glyph(Icons.Rounded.Add, "New Tab", longPress = { model.overlay = Overlay.New }) {
                        model.overlay = Overlay.Palette()
                    }
                }
            }
        }
    }
}

@Composable
internal fun WindowTabs(modifier: Modifier, rail: Boolean) {
    val model = browser
    val space = model.space
    val tabs = remember(space.tabs, space.folders, space.splitStyles) { space.orderedTabs }
    val state = rememberLazyListState()
    LaunchedEffect(space.id, space.selectedId, rail) {
        val index = tabs.indexOfFirst { it.id == space.selectedId }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }
    val entries: LazyListScope.() -> Unit = {
        items(tabs, key = { it.id }) { tab -> WindowTab(tab, rail) }
    }
    if (rail) {
        Tone(space.look.isDark) {
            Column(modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                LazyColumn(Modifier.weight(1f), state, content = entries)
                SpaceSwitcherButton()
                Glyph(Icons.Outlined.Settings, "Settings") { model.overlay = Overlay.Settings() }
            }
        }
    } else LazyRow(modifier, state, content = entries)
}

@Composable
private fun WindowTab(tab: Tab, rail: Boolean) {
    val model = browser
    val active = tab.id == model.space.selectedId
    val iconOnly = rail || tab.placement == Placement.Pinned
    val shape = MaterialTheme.shapes.medium
    Row(Modifier.height(48.dp).width(if (iconOnly) 52.dp else 166.dp).padding(2.dp).clip(shape)
        .background(ink.copy(alpha = if (active) .19f else .055f))
        .semantics { selected = active; if (iconOnly) contentDescription = tab.label }
        .combinedClickable(onClick = { model.select(tab.id) }, onLongClick = { model.overlay = Overlay.TabActions(tab.id) })
        .padding(start = if (iconOnly) 0.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        TabMark(tab)
        if (!iconOnly) {
            Text(tab.label, Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (model.prefs.showClose && !tab.asleep) {
                val saved = tab.placement != Placement.Open
                Glyph(if (saved) Icons.Rounded.Remove else Icons.Rounded.Close,
                    (if (saved) "Unload " else "Close ") + tab.label, glyph = 18.dp) { model.close(tab.id, unload = true) }
            }
        }
    }
}
