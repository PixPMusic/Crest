// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.print.PrintManager
import android.view.KeyEvent
import android.view.KeyEvent.*
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.pauldavis.crest.model.*
import com.pauldavis.crest.ui.copyAddress
import com.pauldavis.crest.web.LivePage
import com.pauldavis.crest.web.WebPool

internal data class Chord(val code: Int, val modifiers: Int = META_CTRL_ON)
internal class BrowserCommand(val title: String, val icon: ImageVector, val keys: Chord?, val run: () -> Unit)

private const val SHIFT = META_CTRL_ON or META_SHIFT_ON
private const val ALT = META_CTRL_ON or META_ALT_ON

/** Build the currently available set from the focused tab. Inactive tabs and a private
 * session never inherit another page's navigation history, clipboard text or commands. */
internal fun browserCommands(context: Context, model: BrowserModel, pages: WebPool): List<BrowserCommand> = buildList {
    if (!model.ready || model.setup || model.recovery || model.selection != null || pages.access.prompt != null) return@buildList
    val palette = model.overlay is Overlay.Palette
    if (!palette && model.overlay != null) return@buildList
    val space = model.space
    val tab = model.tab?.takeUnless { it.kind == Kind.Start }
    val live = pages.current?.takeIf { tab?.id == it.tabId && !it.destroyed && it.spaceId == space.id }
    val prefs = model.prefs
    fun offer(title: String, icon: ImageVector, keys: Chord? = null, run: () -> Unit) {
        add(BrowserCommand(title, icon, keys, run))
    }
    fun panel(destination: Overlay) {
        model.resetChrome()
        model.overlay = destination
    }
    if (!palette) {
        offer("New Tab", Icons.Outlined.AddBox, Chord(KEYCODE_T)) { panel(Overlay.Palette()) }
        offer("Open Location", Icons.Rounded.Search, Chord(KEYCODE_L)) {
            if (tab?.kind == Kind.Web) model.select(tab.id)
            panel(Overlay.Palette(editing = tab?.kind == Kind.Web))
        }
    }
    offer("Settings", Icons.Outlined.Settings, Chord(KEYCODE_COMMA)) { panel(Overlay.Settings()) }
    offer("Show History", Icons.Rounded.History, Chord(KEYCODE_H)) { panel(Overlay.Library(LibraryPage.History)) }
    offer("Downloads", Icons.Rounded.Download, Chord(KEYCODE_J)) { panel(Overlay.Library(LibraryPage.Downloads)) }
    offer("Archive", Icons.Outlined.Archive, Chord(KEYCODE_H, SHIFT)) { panel(Overlay.Library(LibraryPage.Archive)) }
    offer("New Space", Icons.Rounded.GridView) { model.update { it.addSpace() }; model.showTabs() }
    if (space.webIds.isNotEmpty()) {
        offer("Select Tabs", Icons.Rounded.Checklist) { model.startSelection() }
        offer("Select All Tabs", Icons.Rounded.SelectAll) { model.startSelection(space.webIds) }
        offer("Clear Other Tabs", Icons.Rounded.Inventory2) { model.clean(false) }
        offer("Clear All Tabs", Icons.Rounded.ClearAll) { model.clean(true) }
    }
    offer("Getting Started", Icons.Outlined.AutoStories) { model.openGuide() }
    offer(if (model.privateMode) "Exit Private Browsing" else "Private Browsing",
        Icons.Outlined.VisibilityOff, Chord(KEYCODE_N, SHIFT)) { model.switchPrivacy() }
    offer("New Folder", Icons.Outlined.CreateNewFolder) { panel(Overlay.New) }
    offer("Show Tabs", Icons.Outlined.FilterNone, Chord(KEYCODE_S, SHIFT)) { model.showTabs() }
    if (space.folders.any { it.expanded }) {
        offer("Collapse All Folders", Icons.Rounded.UnfoldLess) {
            model.editSpace { it.copy(folders = it.folders.map { f -> f.copy(expanded = false) }) }
            model.showTabs()
        }
    }
    val spaces = model.session.orderedSpaces
    spaces.neighbor(space, 1)?.let { next ->
        offer("Next Space", Icons.Rounded.GridView, Chord(KEYCODE_DPAD_RIGHT, ALT)) { model.showSpace(next.id) }
    }
    spaces.neighbor(space, -1)?.let { previous ->
        offer("Previous Space", Icons.Rounded.GridView, Chord(KEYCODE_DPAD_LEFT, ALT)) { model.showSpace(previous.id) }
    }
    if (!model.privateMode) space.archive.firstOrNull()?.let { closed ->
        offer("Reopen Closed Tab", Icons.Rounded.Restore, Chord(KEYCODE_T, SHIFT)) {
            model.editSpace { it.restore(closed.tab.id) }
            model.select(closed.tab.id)
        }
    }
    val tabs = space.commandTabs
    tabs.neighbor(tab, 1)?.let { next ->
        offer("Next Tab", Icons.AutoMirrored.Rounded.ArrowForward, Chord(KEYCODE_TAB)) { model.select(next.id) }
    }
    tabs.neighbor(tab, -1)?.let { previous ->
        offer("Previous Tab", Icons.AutoMirrored.Rounded.ArrowBack, Chord(KEYCODE_TAB, SHIFT)) { model.select(previous.id) }
    }
    tabs.filterNot { it.id == tab?.id }.maxByOrNull { it.lastUsed }?.let { recent ->
        offer("Most Recent Tab", Icons.Rounded.History) { model.select(recent.id) }
    }
    if (tab == null) return@buildList
    if (!tab.asleep) offer(if (tab.placement == Placement.Open) "Close Tab" else "Unload Tab",
        Icons.Rounded.Close, Chord(KEYCODE_W)) { model.close(tab.id, unload = true) }
    val pinned = tab.placement == Placement.Pinned
    offer(if (pinned) "Unpin Tab" else "Pin Tab", Icons.Outlined.PushPin, Chord(KEYCODE_D, SHIFT)) {
        model.editSpace { it.place(tab.id, if (pinned) Placement.Open else Placement.Pinned) }
        model.dismiss()
    }
    val saved = tab.placement == Placement.Saved
    offer(if (saved) "Move to Open Tabs" else "Save Tab", Icons.Outlined.BookmarkBorder, Chord(KEYCODE_D)) {
        model.editSpace { it.place(tab.id, if (saved) Placement.Open else Placement.Saved) }
        model.dismiss()
    }
    if (tab.kind != Kind.Web) return@buildList
    offer(if (tab.keepLoaded) "Stop Keeping Loaded" else "Keep Loaded",
        if (tab.keepLoaded) Icons.Outlined.LockOpen else Icons.Outlined.Lock) {
        model.editTab(tab.id) { it.copy(keepLoaded = !it.keepLoaded) }
        model.dismiss()
    }
    if (tab.placement == Placement.Open && !tab.asleep) offer("Unload Tab", Icons.Rounded.Remove) { model.unload(tab.id) }
    offer("Duplicate Tab", Icons.Outlined.ContentCopy) { model.addTab(Tab.web(tab.url, tab.title)) }
    offer("Copy Page Link", Icons.Rounded.Link, Chord(KEYCODE_C, SHIFT)) { context.copyAddress(model, tab.url) }
    offer("Copy as Markdown", Icons.Outlined.ContentCopy) { context.copyAddress(model, tab.url, tab.label) }
    offer("Copy Page Title", Icons.Outlined.Title) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Title", tab.title))
        model.dismiss()
        model.tell("Title copied")
    }
    if (!model.privateMode && pages.supportsIsolation) {
        offer("Open in Private Browsing", Icons.Outlined.VisibilityOff) {
            model.switchPrivacy()
            model.navigate(tab.url)
        }
    }
    space.nextSplitTarget(tab.id)?.let { other ->
        offer("Split with Next Tab", Icons.Outlined.ViewWeek, Chord(KEYCODE_BACKSLASH, SHIFT)) {
            model.joinSplit(tab.id, other.id)
        }
    }
    if (tab.splitId != null) {
        val cards = space.cards(tab.id)
        val index = cards.indexOf(tab)
        cards.neighbor(tab, 1)?.let { next ->
            offer("Focus Next Split Card", Icons.Rounded.ViewWeek, Chord(KEYCODE_RIGHT_BRACKET, SHIFT)) { model.select(next.id) }
        }
        cards.neighbor(tab, -1)?.let { previous ->
            offer("Focus Previous Split Card", Icons.Rounded.ViewWeek, Chord(KEYCODE_LEFT_BRACKET, SHIFT)) { model.select(previous.id) }
        }
        fun move(direction: Int) {
            model.editSpace { it.moveCard(tab.id, direction) }
            model.select(tab.id)
        }
        if (index > 0) offer("Move Split Card Left", Icons.AutoMirrored.Rounded.ArrowBack) { move(-1) }
        if (index < cards.lastIndex) offer("Move Split Card Right", Icons.AutoMirrored.Rounded.ArrowForward) { move(1) }
        if (cards.size > 2) offer("Remove from Split View", Icons.Outlined.Tab) {
            model.editSpace { it.separate(tab.id, false) }
            model.select(tab.id)
        }
        offer("Separate Split Tabs", Icons.Rounded.ViewStream) {
            model.editSpace { it.separate(tab.id, true) }
            model.select(tab.id)
        }
    }
    if (tab.placement == Placement.Open && !model.privateMode) offer("Archive Tab", Icons.Outlined.Archive) {
        model.close(tab.id)
    }
    if (live == null) return@buildList
    val page = live.view
    fun reveal() { model.select(tab.id) }
    if (live.canBack) offer("Back", Icons.AutoMirrored.Rounded.ArrowBack, Chord(KEYCODE_DPAD_LEFT, META_ALT_ON)) {
        reveal()
        page.goBack()
    }
    if (live.canForward) offer("Forward", Icons.AutoMirrored.Rounded.ArrowForward, Chord(KEYCODE_DPAD_RIGHT, META_ALT_ON)) {
        reveal()
        page.goForward()
    }
    offer("Reload Page", Icons.Rounded.Refresh, Chord(KEYCODE_R)) { reveal(); page.reload() }
    if (live.loading) offer("Stop Loading", Icons.Rounded.Close) { reveal(); page.stopLoading() }
    offer("Page Actions", Icons.Outlined.MoreHoriz) { reveal(); panel(Overlay.PageActions) }
    offer("Content Blocking", Icons.Outlined.Shield) { reveal(); panel(Overlay.Site) }
    offer("Site Controls", Icons.Outlined.Lock) { reveal(); panel(Overlay.Site) }
    offer("Find on Page", Icons.AutoMirrored.Rounded.ManageSearch, Chord(KEYCODE_F)) {
        reveal()
        model.finding = true
    }
    if (prefs.javaScript && live.error == null) offer("Show Reader", Icons.AutoMirrored.Rounded.Article, Chord(KEYCODE_R, SHIFT)) {
        reveal()
        panel(Overlay.Reader)
    }
    offer(if (tab.desktop) "Request Mobile Site" else "Request Desktop Site", Icons.Outlined.DesktopWindows) {
        model.editTab(tab.id) { it.copy(desktop = !it.desktop) }
        reveal()
    }
    val zoom = tab.zoom ?: prefs.textZoom
    fun resize(value: Int) {
        model.editTab(tab.id) { it.copy(zoom = value.coerceIn(50, 250)) }
        reveal()
    }
    if (zoom < 250) offer("Zoom In", Icons.Rounded.ZoomIn, Chord(KEYCODE_EQUALS)) { resize(zoom + 10) }
    if (zoom > 50) offer("Zoom Out", Icons.Rounded.ZoomOut, Chord(KEYCODE_MINUS)) { resize(zoom - 10) }
    offer("Actual Size", Icons.Rounded.TextFields, Chord(KEYCODE_0)) { resize(100) }
    offer("Print or Save PDF", Icons.Outlined.Print, Chord(KEYCODE_P)) {
        reveal()
        context.printPage(model, live, tab.label)
    }
}

internal fun Context.printPage(model: BrowserModel, live: LivePage, label: String) {
    model.dismiss()
    runCatching {
        getSystemService(PrintManager::class.java).print(label, live.view.createPrintDocumentAdapter(label), null)
    }.onFailure { model.tell("Printing is unavailable.") }
}

/** Normalize alternate keyboards' plus/minus and Page Up/Down without capturing normal typing. */
internal fun normalizeChord(code: Int, modifiers: Int): Chord {
    if (modifiers == META_CTRL_ON || modifiers == SHIFT) {
        if (code == KEYCODE_EQUALS || code == KEYCODE_PLUS || code == KEYCODE_NUMPAD_ADD) return Chord(KEYCODE_EQUALS)
        if (code == KEYCODE_NUMPAD_SUBTRACT) return Chord(KEYCODE_MINUS)
        if (code == KEYCODE_PAGE_DOWN) return Chord(KEYCODE_TAB)
        if (code == KEYCODE_PAGE_UP) return Chord(KEYCODE_TAB, SHIFT)
    }
    return Chord(code, modifiers)
}

internal fun shortcutTarget(session: Session, key: Chord): Pair<String, String?>? {
    if (key.code !in KEYCODE_1..KEYCODE_9) return null
    val index = key.code - KEYCODE_1
    return when (key.modifiers) {
        META_CTRL_ON -> session.active.commandTabs.getOrNull(index)?.let { session.active.id to it.id }
        ALT -> session.orderedSpaces.getOrNull(index)?.let { it.id to null }
        else -> null
    }
}

internal fun runShortcut(context: Context, model: BrowserModel, pages: WebPool, event: KeyEvent): Boolean {
    if (!model.ready || model.setup || model.recovery || model.overlay != null || pages.access.prompt != null ||
        event.action != ACTION_DOWN || event.isMetaPressed || (!event.isCtrlPressed && !event.isAltPressed)) return false
    val mask = event.metaState and (META_CTRL_ON or META_ALT_ON or META_SHIFT_ON)
    val key = normalizeChord(event.keyCode, mask)
    shortcutTarget(model.session, key)?.let { (space, tab) ->
        if (tab != null) model.select(tab, space) else model.showSpace(space)
        return true
    }
    val action = browserCommands(context, model, pages).firstOrNull { it.keys == key } ?: return false
    if (event.repeatCount == 0 || key.code in setOf(KEYCODE_EQUALS, KEYCODE_MINUS, KEYCODE_TAB)) action.run()
    return true
}

internal fun shortcutGroup(context: Context, model: BrowserModel, pages: WebPool): KeyboardShortcutGroup? {
    val items = browserCommands(context, model, pages).mapNotNull { command ->
        command.keys?.let { KeyboardShortcutInfo(command.title, it.code, it.modifiers) }
    }
    if (items.isEmpty()) return null
    return KeyboardShortcutGroup("Crest", items + listOf(
        KeyboardShortcutInfo("Select tab 1–9", KEYCODE_1, META_CTRL_ON),
        KeyboardShortcutInfo("Select Space 1–9", KEYCODE_1, ALT)))
}
