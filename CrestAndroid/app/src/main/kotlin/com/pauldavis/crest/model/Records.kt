// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()
fun now(): Long = System.currentTimeMillis()

enum class Placement { Pinned, Saved, Open }
enum class Kind { Web, Start, Guide, Settings }
enum class AppLinks {
    Always, Ask, Never;

    fun decision(privateMode: Boolean, gesture: Boolean) = when {
        this == Never -> Never
        privateMode || !gesture -> Ask
        else -> this
    }
}

enum class Appearance { System, Light, Dark }
// The core's BarPiece order is also the order of the editor's available buttons.
// When width runs out, keep the address and move lower priority actions into More.
enum class BarPiece(val label: String, val priority: Int = 1) {
    Address("Address", 6), Back("Back", 4), Forward("Forward", 3), Tabs("Tabs", 5), Spaces("Spaces"),
    Site("Site", 5), Reload("Reload", 2), NewTab("New Tab"), Share("Share"), Save("Save"), Find("Find"),
    Reader("Reader"), Downloads("Downloads"), Library("Library"), Private("Private")
}

data class BarControls(
    val row: List<BarPiece> = listOf(BarPiece.Address),
    val lead: BarPiece? = BarPiece.Site,
    val trail: BarPiece? = BarPiece.Reload,
) {
    val pieces get() = row + listOfNotNull(lead, trail)
    val title get() = BarPreset.entries.firstOrNull { it.controls == this }?.label ?: "Custom"

    // A truncated or newer layout must still let the user type an address.
    fun settled(): BarControls {
        val seen = linkedSetOf<BarPiece>()
        val kept = row.filterNotNull().filter(seen::add)
        val ordered = if (seen.add(BarPiece.Address)) listOf(BarPiece.Address) + kept else kept
        return BarControls(ordered, lead?.takeIf(seen::add), trail?.takeIf(seen::add))
    }

    fun without(piece: BarPiece): BarControls =
        if (piece == BarPiece.Address) this else replacing(piece, null)

    fun insert(piece: BarPiece, index: Int): BarControls {
        val rest = without(piece)
        val order = (rest.row - piece).toMutableList()
        order.add(index.coerceIn(0, order.size), piece)
        return rest.copy(row = order)
    }

    // Moving a button into an occupied end swaps the occupant back into its old slot.
    fun atEnd(piece: BarPiece?, leading: Boolean): BarControls {
        if (piece == BarPiece.Address) return this
        val previous = if (leading) lead else trail
        val next = if (piece == null) this else replacing(piece, previous)
        return if (leading) next.copy(lead = piece) else next.copy(trail = piece)
    }

    private fun replacing(piece: BarPiece, other: BarPiece?) = BarControls(
        row.mapNotNull { if (it == piece) other else it },
        if (lead == piece) other else lead,
        if (trail == piece) other else trail,
    )
}

enum class BarPreset(val label: String, val controls: BarControls) {
    Crest("Crest", BarControls(listOf(BarPiece.Back, BarPiece.Forward, BarPiece.Address, BarPiece.Tabs))),
    RightHand("Right Hand", BarControls(listOf(BarPiece.Address, BarPiece.Back, BarPiece.NewTab, BarPiece.Tabs))),
    AddressOnly("Address Only", BarControls(trail = null)),
    Spaces("Spaces", BarControls(listOf(BarPiece.Back, BarPiece.Address, BarPiece.Spaces, BarPiece.Tabs)))
}

enum class WindowPreset(val label: String, val addressInSidebar: Boolean = false) {
    Sidebar("Sidebar", true), TopBar("Top Bar"), TabStrip("Tab Strip"),
    Icons("Icons"), Cards("Cards", true), BottomBar("Bottom Bar")
}

enum class Cleanup(val label: String, val hours: Int) {
    Twelve("After 12 Hours", 12), Day("After 24 Hours", 24), Week("After 7 Days", 168),
    Month("After 30 Days", 720), Never("Never", 0)
}

data class Tab(
    val id: String = newId(),
    val kind: Kind = Kind.Start,
    val url: String = "",
    val title: String = "Start Page",
    val placement: Placement = Placement.Open,
    val folderId: String? = null,
    val splitId: String? = null,
    val splitWeight: Float? = null,
    val lastUsed: Long = now(),
    val alias: String? = null,
    val root: String? = null,
    val asleep: Boolean = false,
    val desktop: Boolean = false,
    val zoom: Int? = null,
    val emoji: String? = null,
    val keepLoaded: Boolean = false,
) {
    val label get() = alias?.takeIf(String::isNotBlank) ?: title.ifBlank { Address.display(url) }
    companion object {
        fun web(url: String, title: String = Address.display(url)) = Tab(kind = Kind.Web, url = url, title = title)
        fun guide() = Tab(kind = Kind.Guide, title = "Getting Started", placement = Placement.Saved)
    }
}

/** Presentation choices belong to the split UUID, never to its first or focused tab. */
data class SplitStyle(
    val title: String? = null,
    val collapsed: Boolean = false,
    val emoji: String? = null,
    val tint: Int? = null,
) {
    val label get() = title?.trim()?.takeIf(String::isNotBlank) ?: "Split View"
}

data class Folder(
    val id: String = newId(),
    val name: String = "New Folder",
    val parentId: String? = null,
    val placement: Placement = Placement.Saved,
    val expanded: Boolean = true,
    val emoji: String? = null,
    val tint: Int? = null,
    val isGroup: Boolean = false,
)

data class Archived(val tab: Tab, val closed: Long = now(), val reason: String = "Closed")
data class Visit(val url: String, val title: String, val time: Long = now(), val count: Int = 1)
data class Download(val number: Long, val url: String, val filename: String, val time: Long = now())
data class SiteSearch(val shortcut: String, val name: String, val template: String)
data class Route(val host: String, val spaceId: String)

data class Preferences(
    val appearance: Appearance = Appearance.System,
    val engine: Engine = Engine.Google,
    val activeCustomEngine: String? = null,
    val engines: List<SiteSearch> = emptyList(),
    val blockAds: Boolean = true,
    val strictBlocking: Boolean = false,
    val disabledSites: Set<String> = emptySet(),
    val blockedHosts: Set<String> = emptySet(),
    val clearTracking: Boolean = true,
    val javaScript: Boolean = true,
    val images: Boolean = true,
    val thirdPartyCookies: Boolean = false,
    val saveHistory: Boolean = true,
    val textZoom: Int = 100,
    val fullAddress: Boolean = false,
    val addressTop: Boolean = false,
    val compactBar: BarControls = BarPreset.Crest.controls,
    val windowPreset: WindowPreset = WindowPreset.Sidebar,
    val showClose: Boolean = true,
    val compactTabs: Boolean = false,
    val showCount: Boolean = false,
    val spaceDots: Boolean = false,
    val pinColumns: Int = 4,
    val reduceMotion: Boolean = false,
    val newTabFirst: Boolean = true,
    val followNewTabs: Boolean = false,
    val followMoved: Boolean = true,
    val sameFolder: Boolean = false,
    val keepSaved: Boolean = true,
    val resetPins: Boolean = false,
    val resetSaved: Boolean = false,
    val tidy: Boolean = false,
    val showSuggestions: Boolean = false,
    val resultOrder: List<String> = listOf("Tabs", "Search", "History", "Actions"),
    val suggestHistory: Boolean = true,
    val suggestTabs: Boolean = true,
    val showCommands: Boolean = true,
    val showCalculator: Boolean = true,
    val privateEngine: Engine = Engine.DuckDuckGo,
    val tabProviders: Boolean = true,
    val shortcutMode: String = "After $ and a shortcut",
    val blended: Boolean = false,
    val preferTabs: Boolean = true,
    val showReasons: Boolean = false,
    val topHit: Boolean = true,
    val peekTime: Int = 240,
    val rememberRoute: Boolean = true,
    val quickArchive: Int = 6,
    val offerTranslation: Boolean = true,
    val autoTranslate: Boolean = false,
    val followAccent: Boolean = true,
    val sidebarRight: Boolean = false,
    val sidebarWidth: Float? = null,
    val bookSidebarWidth: Float? = null,
    val floatingSidebar: Boolean = false,
    val openLastPage: Boolean = true,
    val startupSpace: String? = null,
    val peek: Boolean = true,
    val externalPreview: Boolean = true,
    val appLinks: AppLinks = AppLinks.Ask,
    val routes: List<Route> = emptyList(),
    val autofill: Boolean = true,
    val confirmDownloads: Boolean = true,
    val hideOnScroll: Boolean = false,
    val readerFont: String = "Serif",
    val readerSize: Int = 18,
    val readerTheme: String = "Paper",
    val sidebarOpacity: Float = .14f,
    val customHighlight: Int? = null,
    val libraryGrid: Boolean = false,
) {
    val custom get() = engines.firstOrNull { it.shortcut == activeCustomEngine }
}

fun Preferences.resetAppearance(): Preferences = Preferences().let { defaults ->
    copy(compactBar = defaults.compactBar, windowPreset = defaults.windowPreset,
        appearance = defaults.appearance, addressTop = defaults.addressTop, fullAddress = defaults.fullAddress,
        showClose = defaults.showClose, showCount = defaults.showCount, compactTabs = defaults.compactTabs,
        spaceDots = defaults.spaceDots, pinColumns = defaults.pinColumns, reduceMotion = defaults.reduceMotion,
        followAccent = defaults.followAccent, sidebarRight = defaults.sidebarRight, sidebarWidth = null, bookSidebarWidth = null, textZoom = defaults.textZoom,
        sidebarOpacity = defaults.sidebarOpacity, customHighlight = null, hideOnScroll = defaults.hideOnScroll)
}
