// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pauldavis.crest.model.*
import com.pauldavis.crest.web.SlackLink
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryPage { All, History, Archive, Downloads }
enum class Panel {
    General, Tabs, Search, Appearance, Links, Spaces, Privacy, Blocking, Autofill, Advanced, About,
    Details, SiteSearch, SpaceEditor, ClearData, Rules, Routes, Licenses
}

sealed interface Overlay {
    data class Palette(val editing: Boolean = false) : Overlay
    class Settings(initial: Panel? = null) : Overlay {
        var path by mutableStateOf(listOfNotNull(initial))
        var query by mutableStateOf("")
        var selectedSpace by mutableStateOf<String?>(null)
        var previousTab: String? = null
    }
    data class Library(val page: LibraryPage = LibraryPage.All) : Overlay
    data class TabActions(val id: String) : Overlay
    data class FolderActions(val id: String) : Overlay
    data class SplitActions(val id: String) : Overlay
    data class SpaceEditor(val id: String, val new: Boolean = false) : Overlay
    sealed interface PagePrompt : Overlay
    data class Link(val url: String) : PagePrompt
    class OpenSlack(val link: SlackLink, val source: String) : PagePrompt
    data class DownloadRequest(val url: String, val filename: String, val mime: String?) : PagePrompt
    data class Peek(val tab: Tab, val external: Boolean, val prompt: PagePrompt? = null) : Overlay {
        constructor(url: String, external: Boolean = false) : this(Tab.web(url), external)
    }
    data object Selection : Overlay
    data object SpaceSwitcher : Overlay
    data object PageActions : Overlay
    data object Site : Overlay
    data object New : Overlay
    data object Reader : Overlay
    data object Translate : Overlay
    data object BackHistory : Overlay
    data object ForwardHistory : Overlay
}

/** Only the visible page can present a request. Opening and dismissing a child
 * prompt keeps the temporary tab's identity so Compose retains its WebView. */
internal fun Overlay?.withPagePrompt(prompt: Overlay.PagePrompt, source: String?, selected: String?): Overlay? {
    if (this is Overlay.Peek) {
        if (source != null && (source != tab.id || this.prompt != null)) return this
        return copy(prompt = prompt)
    }
    return if (source == null || source == selected) prompt else this
}

internal fun Overlay?.dismissed(): Overlay? =
    if (this is Overlay.Peek && prompt != null) copy(prompt = null) else null

data class Notice(val message: String, val action: String? = null, val run: (() -> Unit)? = null)

/** UI navigation is ephemeral. Only the normal, immutable session reaches the file writer. */
class BrowserModel(app: Application) : AndroidViewModel(app) {
    private val store = CoreWorkspaceStore(File(app.filesDir, "session.json"))
    private val writes = Channel<Session>(Channel.CONFLATED)
    private var normal by mutableStateOf(Session())
    private var isolated by mutableStateOf<Session?>(null)
    private var pendingAddress: String? = null
    val session get() = isolated ?: normal
    val privateMode get() = isolated != null
    val space get() = session.active
    val tab get() = space.selected
    val prefs get() = session.settings
    val profile get() = session.spaces.first { it.id == space.profileId }
    val visibleTab get() = tab.takeIf { session.showingPage }
    val visiblePage get() = visibleTab != null
    val allSpaces get() = normal.spaces + isolated?.spaces.orEmpty()
    var ready by mutableStateOf(false)
        private set
    var recovery by mutableStateOf(false)
        private set
    var setup by mutableStateOf(false)
    var overlay by mutableStateOf<Overlay?>(null)
    private val settingsTabs = mutableMapOf<String, Overlay.Settings>()
    var selection by mutableStateOf<Set<String>?>(null)
        private set
    var lastInteraction = now()
    var finding by mutableStateOf(false)
    var collapsed by mutableStateOf(false)
    var notice by mutableStateOf<Notice?>(null)
    var webCommand by mutableStateOf<Navigation?>(null)
        private set
    data class Navigation(val tabId: String, val url: String, val id: String = newId())

    init {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { runCatching { store.read() } }
            recovery = restored.isFailure
            val loaded = restored.getOrElse { Session() }
            val start = loaded.settings.startupSpace?.takeIf { id -> loaded.spaces.any { it.id == id } }
            normal = loaded.copy(
                activeId = start ?: loaded.activeId,
                showingPage = loaded.showingPage && loaded.settings.openLastPage && start == null,
                spaces = loaded.spaces.map { it.clear(keepCurrent = true, at = now()).retain(now()) }
            )
            setup = !normal.onboarded
            ready = true
            if (!setup && !recovery) {
                if (!normal.settings.openLastPage) overlay = Overlay.Palette()
                openPending()
                if (normal != loaded) writes.trySend(normal)
            }
            for (value in writes) {
                val saved = withContext(Dispatchers.IO) { runCatching { store.save(value) } }
                if (saved.isFailure) tell("CrestCore couldn’t save the workspace.")
            }
        }
    }

    fun maintainWorkspace() {
        if (!ready || recovery) return
        val time = now()
        val next = normal.copy(spaces = normal.spaces.map { it.clear(keepCurrent = true, at = time).retain(time) })
        if (next != normal) {
            normal = next
            writes.trySend(next)
        }
    }

    fun recover() {
        val file = File(getApplication<Application>().filesDir, "session.json")
        if (file.exists() && !file.renameTo(File(file.parentFile, "recovery-${now()}.json"))) {
            tell("Couldn’t copy the previous session.")
            return
        }
        recovery = false
    }

    fun update(edit: (Session) -> Session) {
        val next = edit(session)
        if (next == session) return
        if (next.spaces.size > MAX_SPACES) return tell("Crest supports up to $MAX_SPACES Spaces.")
        next.spaces.forEach { space ->
            val before = session.spaces.firstOrNull { it.id == space.id }
            if (space === before) return@forEach
            if (space.tabs !== before?.tabs && space.tabs.size > MAX_PINS &&
                space.tabs.count { it.placement == Placement.Pinned } > MAX_PINS)
                return tell("Each Space can hold up to $MAX_PINS pinned tabs.")
            if (space.tabs.size > MAX_WEB_TABS && space.webIds.size > MAX_WEB_TABS)
                return tell("This Space has reached its tab limit.")
            val folders = space.folders
            if (folders === before?.folders) return@forEach
            if (folders.size > MAX_FOLDERS) return tell("This Space has reached its folder limit.")
            if (folders.size > MAX_FOLDER_DEPTH) {
                val parents = folders.associate { it.id to it.parentId }
                for (folder in folders) {
                    var parent = folder.parentId
                    var depth = 1
                    while (parent != null) {
                        if (++depth > MAX_FOLDER_DEPTH) return tell("Folders can be nested up to $MAX_FOLDER_DEPTH levels.")
                        parent = parents[parent]
                    }
                }
            }
        }
        selection?.let { ids ->
            selection = if (next.activeId != session.activeId) null else ids.intersect(next.active.webIds)
        }
        if (privateMode) isolated = next
        else {
            check(next.spaces.none { it.privateMode })
            normal = next
            if (ready && !recovery) writes.trySend(next)
        }
    }

    // Keep Settings navigation local to its tab, outside the persisted workspace.
    fun settingsFor(id: String) = settingsTabs.getOrPut(id) { Overlay.Settings() }

    fun adaptSettings(wide: Boolean) {
        val request = overlay as? Overlay.Settings
        val current = visibleTab
        if (wide && request != null) {
            val target = space.tabs.firstOrNull { it.kind == Kind.Settings }
                ?: Tab(kind = Kind.Settings, title = "Settings")
            val navigation = settingsTabs.getOrPut(target.id) { request }
            if (navigation !== request && request.path.isNotEmpty()) {
                navigation.path = request.path
                navigation.query = request.query
                navigation.selectedSpace = request.selectedSpace
            }
            if (current?.id != target.id) navigation.previousTab = current?.id
            resetChrome()
            update { it.change(space.id) { s -> s.add(target, first = prefs.newTabFirst) }.copy(showingPage = true) }
        } else if (!wide && overlay == null && current?.kind == Kind.Settings) {
            val sheet = settingsFor(current.id)
            close(current.id)
            overlay = sheet
        }
    }

    fun pruneSettings() {
        settingsTabs.keys.removeAll { id -> allSpaces.none { it.tab(id) != null } }
    }

    fun editSpace(id: String = space.id, change: (Space) -> Space) = update { it.change(id, change) }
    fun editTab(id: String, change: (Tab) -> Tab) = editSpace { it.changeTab(id, change) }
    fun preferences(change: (Preferences) -> Preferences) = update { it.copy(settings = change(it.settings)) }
    fun tell(message: String, action: String? = null, run: (() -> Unit)? = null) {
        notice = Notice(message, action, run)
    }

    fun startSelection(ids: Set<String> = emptySet()) {
        showTabs()
        selection = ids.intersect(space.webIds)
    }

    fun endSelection() { selection = null; if (overlay == Overlay.Selection) dismiss() }

    fun toggleSelection(ids: Set<String>) {
        val current = selection ?: return
        val available = ids.intersect(space.webIds)
        selection = if (current.containsAll(available)) current - available else current + available
    }

    internal fun showPagePrompt(prompt: Overlay.PagePrompt, source: String? = null) {
        overlay = overlay.withPagePrompt(prompt, source, tab?.id)
    }

    fun dismiss() { overlay = overlay.dismissed() }

    fun resetChrome() {
        selection = null
        overlay = null
        finding = false
        collapsed = false
    }

    fun finishSetup() {
        val first = session.orderedSpaces.first()
        val guide = first.tabs.find { it.kind == Kind.Guide } ?: Tab.guide()
        update { it.change(first.id) { s -> s.add(guide) }.copy(activeId = first.id, onboarded = true, showingPage = true) }
        setup = false
        resetChrome()
        openPending()
    }

    fun switchPrivacy() {
        resetChrome()
        webCommand = null
        notice = null
        isolated = if (privateMode) null else Session.privateSession(normal.settings)
        if (privateMode) overlay = Overlay.Palette()
    }

    fun showSpace(id: String) {
        if (session.spaces.none { it.id == id }) return
        update { it.copy(activeId = id, showingPage = false) }
        resetChrome()
    }

    fun showTabs() {
        resetChrome()
        update { it.copy(showingPage = false) }
    }

    fun select(id: String, inSpace: String = space.id) {
        val selected = session.spaces.find { it.id == inSpace }?.tab(id) ?: return
        if (selected.kind == Kind.Settings && id != tab?.id) {
            settingsFor(id).previousTab = visibleTab?.takeIf { inSpace == space.id }?.id
        }
        resetChrome()
        update { it.change(inSpace) { s -> s.select(id) }.copy(activeId = inSpace, showingPage = true) }
    }

    fun addTab(tab: Tab, focus: Boolean = true) {
        resetChrome()
        update { it.change(it.activeId) { s ->
            val newTab = if (prefs.sameFolder && tab.placement == Placement.Open && s.selected?.placement == Placement.Open)
                tab.copy(folderId = s.selected?.folderId) else tab
            s.add(newTab, focus, prefs.newTabFirst) }
            .copy(showingPage = focus || it.showingPage) }
        if (!focus) tell("Tab opened", "View") { select(tab.id) }
    }

    fun openGuide() {
        val existing = space.tabs.find { it.kind == Kind.Guide }
        if (existing != null) select(existing.id) else addTab(Tab.guide())
    }

    fun navigate(url: String, replace: Boolean = false) {
        if (!Address.isWeb(url)) { tell("Use an http or https address."); return }
        val current = tab
        if (current != null && replace && current.kind in setOf(Kind.Web, Kind.Start)) {
            resetChrome()
            if (current.kind == Kind.Web) webCommand = Navigation(current.id, url)
            update { it.change(space.id) { s ->
                s.changeTab(current.id) { t -> t.copy(kind = Kind.Web, url = url, title = Address.display(url), lastUsed = now()) }
            }.copy(showingPage = true) }
        } else addTab(Tab.web(url))
    }
    fun consumed(command: Navigation) { if (command == webCommand) webCommand = null }

    fun external(input: String) {
        pendingAddress = input
        if (ready && !setup && !recovery) openPending()
    }
    private fun openPending() {
        val input = pendingAddress ?: return
        pendingAddress = null
        val url = session.resolve(input) ?: return
        val host = Address.host(url)
        prefs.route(host)?.let { showSpace(it.spaceId) }
        if (prefs.externalPreview) overlay = Overlay.Peek(url, external = true) else navigate(url)
    }

    fun joinSplit(first: String, second: String, link: Tab? = null) {
        val origin = space
        val draft = link?.let { origin.add(it, select = false, first = false) } ?: origin
        if (!draft.canSplit(first, second)) return
        resetChrome()
        update { it.change(origin.id) { draft.split(first, second) }.copy(showingPage = true) }
    }

    fun closeSplit(id: String) {
        val before = space
        val cards = before.tabs.filter { it.splitId == id }
        if (cards.isEmpty() || cards.any { it.placement != Placement.Open }) return
        val ids = cards.mapTo(mutableSetOf()) { it.id }
        resetChrome()
        editSpace { it.remove(ids) }
        if (before.selectedId in ids) showTabs()
        if (!privateMode) tell("Split closed", "Undo") {
            editSpace(before.id) { entry -> entry.restoreSplit(before, id) }
        }
    }

    fun unload(id: String) {
        val item = space.tab(id) ?: return
        if (item.placement != Placement.Open) { close(id, unload = true); return }
        if (item.kind != Kind.Web) return
        resetChrome()
        editSpace { s ->
            s.separate(id, all = false).changeTab(id) { it.copy(asleep = true) }
                .copy(selectedId = s.selectedId?.takeUnless { it == id })
        }
        if (tab == null) showTabs()
    }

    fun close(id: String, unload: Boolean = false) {
        val item = space.tab(id) ?: return
        resetChrome()
        if (item.kind == Kind.Settings) {
            val previous = settingsTabs.remove(id)?.previousTab
            editSpace { space ->
                val remaining = space.remove(setOf(id), archiveTabs = false)
                if (space.selectedId == id && previous != null) remaining.select(previous) else remaining
            }
            if (tab == null) showTabs()
            return
        }
        if (unload && item.placement != Placement.Open && (prefs.keepSaved || item.placement == Placement.Pinned)) {
            val reset = if (item.placement == Placement.Pinned) prefs.resetPins else prefs.resetSaved
            editSpace { s ->
                s.changeTab(id) { it.copy(asleep = true, splitId = null, splitWeight = null,
                    url = if (reset && it.root != null && Address.isWeb(it.root)) it.root else it.url) }
                    .normalizeSplits().copy(selectedId = s.selectedId?.takeUnless { it == id })
            }
            if (tab == null) showTabs()
            return
        }
        archiveTabs(setOf(id), "Tab closed")
    }

    /** Use the same reversible operation for an individual row, a multi-selection
     * and the clear button. Private sessions keep no recently closed items. */
    fun archiveTabs(ids: Set<String>, message: String, reason: String = "Closed") {
        val before = space
        if (ids.isEmpty() || before.tabs.count { it.id in ids } != ids.size) return
        resetChrome()
        editSpace(before.id) { it.remove(ids, reason) }
        if (before.selectedId in ids) showTabs()
        if (!privateMode) tell(message, "Undo") {
            // A restored tab might already have moved to a different Space.
            if (session.spaces.none { s -> s.tabs.any { it.id in ids } }) {
                editSpace(before.id) { it.undoRemoval(before, ids) }
            }
        }
    }

    fun clean(all: Boolean) {
        val ids = space.tabs.filter { it.placement == Placement.Open && it.kind != Kind.Start &&
            (all || it.id != space.selectedId) }.mapTo(hashSetOf()) { it.id }
        val count = ids.size
        if (count > 0) archiveTabs(ids, if (count == 1) "1 tab cleared" else "$count tabs cleared", "Cleared")
        showTabs()
    }

    /** A callback from a discarded WebView must never repopulate a tab or cross a profile boundary. */
    fun loaded(spaceId: String, tabId: String, url: String, title: String, record: Boolean) {
        if (!Address.isWeb(url)) return
        val owner = session.spaces.find { it.id == spaceId } ?: return
        val item = owner.tab(tabId)?.takeIf { !it.asleep && it.kind == Kind.Web } ?: return
        if (webCommand?.tabId == tabId && webCommand?.url != url) return
        val label = title.trim().take(512).ifBlank { if (item.url == url) item.title else Address.display(url) }
        update { current ->
            val changed = current.change(owner.id) { it.changeTab(tabId) { t -> t.copy(url = url, title = label) } }
            if (record && !owner.privateMode && prefs.saveHistory && owner.saveHistory) {
                changed.change(owner.profileId) { it.visited(url, label) }
            } else changed
        }
    }
}
