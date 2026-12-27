// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout as MeasuredLayout
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.model.Layout
import com.pauldavis.crest.web.*

@Composable
fun BrowserPage(tab: Tab) {
    val model = browser
    val pages = LocalPages.current
    val live = pages.get(tab.id)
    if (live != null) TranslationOffer(live)
    val bg = when (tab.kind) {
        Kind.Guide -> if (dark) Cinder else Cream
        else -> if (dark) Color(0xff222222) else Color(0xffeeeeee)
    }
    val split = if (tab.splitId == null) emptyList() else model.space.cards(tab.id)
    val plan = LocalWindowPlan.current
    val spread = LocalPanes.current?.spread == true
    if (tab.kind == Kind.Start) {
        CommandPalette(Overlay.Palette())
        return
    }
    val pageBar = !plan.wide || spread
    val top = pageBar && model.prefs.addressTop && !model.finding
    val guide = tab.kind == Kind.Guide
    BoxWithConstraints(Modifier.fillMaxSize().background(if (plan.wide && split.size > 1) Color.Transparent else bg).safeDrawingPadding()) {
        val compactFind = model.finding && maxHeight < 264.dp
        val motion = rememberTabMotion(tab, maxWidth, animatePage = !plan.wide && !model.prefs.reduceMotion)
        // Measure the actual controls, including the split switcher and find field. A website
        // with a fixed footer or top navigation must be able to use every pixel of its viewport.
        MeasuredLayout(modifier = Modifier.fillMaxSize(), content = {
            TabSwipeStage(motion, tab, if (plan.wide && split.size > 1) Color.Transparent else bg) { slot, adjacent ->
                when {
                    adjacent && slot.kind != Kind.Web -> TabPlaceholder(slot, Modifier.fillMaxSize())
                    slot.kind == Kind.Guide -> GettingStarted(bottomBar = pageBar && !top)
                    plan.wide && split.size > 1 -> SplitPages(split, tab.id, spread)
                    else -> WebContent(slot, Modifier.fillMaxSize(), adjacent = adjacent)
                }
            }
            val beside = split.size > 1 && (spread || this@BoxWithConstraints.maxWidth >= 650.dp) &&
                !model.finding && !model.collapsed
            val left = when {
                spread -> plan.copy(right = !plan.right,
                    sidebar = (this@BoxWithConstraints.maxWidth.value - plan.sidebar - plan.gap).coerceAtLeast(1f))
                else -> null
            }
            val leading = when {
                spread -> Modifier.detail(plan, true)
                beside -> Modifier.padding(start = (split.size * 48 + 118).dp)
                else -> Modifier
            }
            Box(Modifier.fillMaxWidth()) {
                if (beside) {
                    val gutter = if (left != null) Modifier.fillMaxWidth().detail(left, true)
                        else Modifier.width((split.size * 48 + 118).dp)
                    Box(Modifier.align(Alignment.CenterStart).then(gutter), contentAlignment = Alignment.Center) {
                        SplitControls(split, tab.id)
                    }
                }
                Column(Modifier.fillMaxWidth().then(leading), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (model.finding && live != null) FindBar(live)
                    if (split.size > 1 && !compactFind && !beside) SplitControls(split, tab.id)
                    if (pageBar && model.collapsed && !model.finding) {
                        ActionSurface(Modifier.padding(bottom = 5.dp).height(38.dp)) {
                            Text(Address.display(live?.displayedUrl(tab) ?: tab.url), Modifier.clickable { model.collapsed = false }.padding(horizontal = 18.dp),
                                fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (pageBar && !compactFind) Toolbar(tab, live, motion)
                }
            }
        }) { children, constraints ->
            val controls = children[1].measure(constraints.copy(minHeight = 0))
            val overlay = guide && pageBar && !top
            val height = if (overlay) constraints.maxHeight else (constraints.maxHeight - controls.height).coerceAtLeast(0)
            val content = children[0].measure(Constraints.fixed(constraints.maxWidth, height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                content.place(0, if (top) controls.height else 0)
                controls.place(0, if (top) 0 else constraints.maxHeight - controls.height)
            }
        }
    }
}

@Composable
fun WebContent(tab: Tab, modifier: Modifier, transient: Boolean = false, adjacent: Boolean = false) {
    val model = browser
    val pool = LocalPages.current
    val space = model.space
    val isDark = dark
    val prefs = model.prefs
    val cached = if (adjacent) pool.get(tab.id)?.takeIf {
        !space.privateMode && !tab.asleep && !it.destroyed && !it.transient && it.dark == isDark &&
            it.spaceId == space.id && it.profile == pool.profileName(space)
    } else null
    if (adjacent && cached == null) {
        TabPlaceholder(tab, modifier)
        return
    }
    if (!pool.supportsIsolation) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Heading("WebView profiles unavailable", 22)
                Foot("Update Android System WebView to open pages with separate website data for each Space.", align = TextAlign.Center)
                if (space.privateMode) Pill("Exit Private Browsing") { model.switchPrivacy() }
            }
        }
        return
    }
    var retry by remember(tab.id) { mutableIntStateOf(0) }
    val page = remember(tab.id, space.id, isDark, retry) { cached ?: pool.acquire(space, tab, isDark, transient) }
    LaunchedEffect(prefs, tab.desktop, tab.zoom, space.blockAds) {
        if (!page.destroyed) pool.configure(page, space, tab, prefs)
    }
    val navigation = model.webCommand
    LaunchedEffect(navigation, page) {
        if (navigation != null && navigation.tabId == tab.id && !page.destroyed) {
            page.view.loadUrl(navigation.url)
            model.consumed(navigation)
        }
    }
    Box(modifier) {
        if (!page.destroyed) key(page) {
            AndroidView(factory = { context ->
                FrameLayout(context).apply {
                    (page.view.parent as? ViewGroup)?.removeView(page.view)
                    addView(page.view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            }, modifier = Modifier.fillMaxSize(), update = { frame ->
                if (page.view.parent === frame) {
                    frame.importantForAccessibility = if (adjacent) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    // Paused Chromium surfaces stay blank while their layout is changing.
                    // Resume the already-loaded renderer for the drag and pause on detach.
                    page.view.onResume()
                    if (!adjacent) page.lastUse = now()
                }
            }, onReset = null, onRelease = { frame ->
                // Reflow can attach the same WebView to a new slot before releasing the old one.
                // Only its actual parent can pause it or take the final preview.
                if (!page.destroyed && page.view.parent === frame) {
                    page.thumbnail()
                    page.detach()
                    if (page.transient) pool.release(tab.id)
                }
            })
        }
        val error = page.error
        if (error != null || page.destroyed) Box(Modifier.fillMaxSize().background(canvasColor), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Outlined.CloudOff, null, Modifier.size(50.dp), tint = secondary)
                Heading("Can’t open this page", 22)
                Text(Address.host(tab.url), color = activeColor)
                Foot(error?.message ?: "The page stopped responding.", align = TextAlign.Center)
                Pill("Try Again") { if (page.destroyed) retry++ else page.view.loadUrl(error?.address ?: tab.url) }
            }
        }
    }
}

@Composable
private fun Toolbar(tab: Tab, live: LivePage?, motion: TabMotion) {
    val model = browser
    val panes = LocalPanes.current
    val layout = if (panes == null) model.prefs.compactBar else BarPreset.Crest.controls
    val surface = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (dark) .87f else .83f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fitted = remember(layout, maxWidth, live?.canForward) {
            val controls = layout.settled()
            // Keep the complete layout in preferences, even on a narrow cover
            // display. Reserve a touch target for More only when it is needed.
            val effective = if (controls == BarPreset.Crest.controls && live?.canForward != true)
                controls.without(BarPiece.Forward) else controls
            val pieces = effective.pieces - BarPiece.Address
            val count = ((maxWidth.value - 30f - 92f) / 48f).toInt().coerceAtLeast(0)
            val overflow = if (pieces.size <= count) emptyList() else {
                val keep = pieces.sortedByDescending { it.priority }.take((count - 1).coerceAtLeast(0))
                pieces - keep.toSet()
            }
            overflow.fold(effective, BarControls::without) to overflow
        }
        val (controls, overflow) = fitted
        BottomAppBar(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)
            .height(60.dp).toolbarContainer(MaterialTheme.shapes.extraLarge)
            .tabGestures(tab, motion) { panes?.toggle?.invoke() ?: model.showTabs() },
            containerColor = surface, contentColor = ink, contentPadding = PaddingValues(horizontal = 5.dp),
            windowInsets = WindowInsets(0)) {
            controls.row.forEach { piece ->
                if (piece == BarPiece.Address) AddressField(tab, live, Modifier.weight(1f), controls = controls)
                else BarButton(piece, tab, live)
            }
            if (overflow.isNotEmpty()) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    Glyph(Icons.Rounded.MoreVert, "More controls") { menu = true }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        overflow.forEach { piece -> BarButton(piece, tab, live, closeMenu = { menu = false }) }
                    }
                }
            }
        }
    }
}

internal val BarPiece.icon: ImageVector
    get() = when (this) {
        BarPiece.Address -> Icons.Rounded.Search
        BarPiece.Back -> Icons.AutoMirrored.Rounded.KeyboardArrowLeft
        BarPiece.Forward -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
        BarPiece.Tabs -> Icons.Outlined.FilterNone
        BarPiece.Spaces -> Icons.Rounded.GridView
        BarPiece.Site -> Icons.Outlined.MoreHoriz
        BarPiece.Reload -> Icons.Rounded.Refresh
        BarPiece.NewTab -> Icons.Rounded.Add
        BarPiece.Share -> Icons.Outlined.Share
        BarPiece.Save -> Icons.Outlined.BookmarkBorder
        BarPiece.Find -> Icons.AutoMirrored.Rounded.ManageSearch
        BarPiece.Reader -> Icons.AutoMirrored.Outlined.Article
        BarPiece.Downloads -> Icons.Outlined.Download
        BarPiece.Library -> Icons.AutoMirrored.Outlined.LibraryBooks
        BarPiece.Private -> Icons.Outlined.VisibilityOff
    }

@Composable
private fun BarButton(piece: BarPiece, tab: Tab, live: LivePage?, embedded: Boolean = false,
                      closeMenu: (() -> Unit)? = null) {
    val model = browser
    val context = LocalContext.current
    val panes = LocalPanes.current
    val saved = tab.placement == Placement.Saved
    val loading = live?.loading == true
    val label = when {
        piece == BarPiece.Site -> "Page Actions"
        piece == BarPiece.Save -> if (saved) "Move to Open Tabs" else "Save Tab"
        piece == BarPiece.Reload && loading -> "Stop"
        piece == BarPiece.Private -> if (model.privateMode) "Exit Private Browsing" else "Private Browsing"
        piece == BarPiece.Tabs && panes != null -> "Show sidebar"
        else -> piece.label
    }
    val icon = when {
        piece == BarPiece.Save && saved -> Icons.Rounded.Bookmark
        piece == BarPiece.Reload && loading -> Icons.Rounded.Close
        piece == BarPiece.Tabs && panes != null -> Icons.AutoMirrored.Outlined.ViewSidebar
        else -> piece.icon
    }
    val enabled = when (piece) {
        BarPiece.Back -> live?.canBack == true
        BarPiece.Forward -> live?.canForward == true
        BarPiece.Save, BarPiece.Share, BarPiece.Site, BarPiece.Reload, BarPiece.Find -> live != null
        BarPiece.Reader -> live != null && model.prefs.javaScript && live.error == null
        BarPiece.Downloads -> !model.privateMode
        else -> true
    }
    fun run() {
        closeMenu?.invoke()
        when (piece) {
            BarPiece.Back -> live?.view?.goBack()
            BarPiece.Forward -> live?.view?.goForward()
            BarPiece.Tabs -> panes?.toggle?.invoke() ?: model.showTabs()
            BarPiece.Spaces -> model.overlay = Overlay.SpaceSwitcher
            BarPiece.Site -> model.overlay = Overlay.PageActions
            BarPiece.Reload -> if (loading) live?.view?.stopLoading() else live?.view?.reload()
            BarPiece.NewTab -> model.overlay = Overlay.Palette()
            BarPiece.Share -> if (live != null) context.shareAddress(model, live.displayedUrl(tab), tab.label)
            BarPiece.Save -> model.editSpace { it.place(tab.id, if (saved) Placement.Open else Placement.Saved) }
            BarPiece.Find -> model.finding = true
            BarPiece.Reader -> model.overlay = Overlay.Reader
            BarPiece.Downloads -> model.overlay = Overlay.Library(LibraryPage.Downloads)
            BarPiece.Library -> model.overlay = Overlay.Library()
            BarPiece.Private -> model.switchPrivacy()
            BarPiece.Address -> Unit // Rendered by AddressField.
        }
    }
    if (closeMenu != null) {
        DropdownMenuItem(text = { Text(label) }, onClick = ::run, enabled = enabled, leadingIcon = { Icon(icon, null) })
        return
    }
    val hold = when (piece) {
        BarPiece.Back -> Overlay.BackHistory
        BarPiece.Forward -> Overlay.ForwardHistory
        BarPiece.Tabs -> Overlay.Palette()
        BarPiece.Site, BarPiece.Reload -> Overlay.Site
        BarPiece.NewTab -> Overlay.New
        BarPiece.Library -> Overlay.Library(LibraryPage.History)
        else -> null
    }
    if (piece == BarPiece.Spaces) SpaceSwitcherButton()
    else if (piece == BarPiece.Private) IconButton(onClick = ::run) { PrivateGlasses(24.dp, ink, description = label) }
    else Glyph(icon, label, glyph = if (embedded) 19.dp else 22.dp, size = if (embedded) 38.dp else 48.dp,
        enabled = enabled, tint = if (embedded) secondary else ink,
        longPress = hold?.let { { model.overlay = it } }, click = ::run)
}

@Composable
internal fun HistoryButtons(live: LivePage?, forward: Boolean = true, fixed: Boolean = false) {
    val model = browser
    Glyph(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Back", enabled = live?.canBack == true,
        longPress = { model.overlay = Overlay.BackHistory }) { live?.view?.goBack() }
    if (forward && (fixed || live?.canForward == true)) {
        if (!fixed) VerticalDivider(Modifier.height(18.dp), color = secondary.copy(.24f))
        Glyph(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Forward", enabled = live?.canForward == true,
            longPress = { model.overlay = Overlay.ForwardHistory }) { live?.view?.goForward() }
    }
}

@Composable
internal fun ReloadButton(live: LivePage?, embedded: Boolean = false) {
    val model = browser
    val loading = live?.loading == true
    Glyph(if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh, if (loading) "Stop" else "Reload",
        glyph = if (embedded) 19.dp else 22.dp, size = if (embedded) 38.dp else 48.dp, enabled = live != null,
        longPress = { model.overlay = Overlay.Site }) { if (loading) live?.view?.stopLoading() else live?.view?.reload() }
}

@Composable
internal fun AddressField(tab: Tab?, live: LivePage?, modifier: Modifier, reload: Boolean = false,
                          sidebar: Boolean = false, controls: BarControls? = null) {
    val model = browser
    val web = tab?.kind == Kind.Web && !tab.asleep
    val address = if (web) Address.display(live?.displayedUrl(tab) ?: tab.url, model.prefs.fullAddress)
        else "Search or enter website"
    Surface(modifier.height(48.dp), color = if (dark) Color.White.copy(.09f) else Ink.copy(.08f),
        contentColor = ink, shape = if (sidebar) MaterialTheme.shapes.large else CircleShape) {
        Row(Modifier.fillMaxSize().drawBehindProgress(live).padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (controls != null && tab != null) {
                controls.lead?.let { BarButton(it, tab, live, embedded = true) }
            } else if (!sidebar) {
                if (live != null) Glyph(Icons.Outlined.MoreHoriz, "Page Actions", glyph = 20.dp, size = 38.dp, tint = secondary) {
                    model.overlay = Overlay.PageActions
                } else Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = secondary)
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "Address" }
                .combinedClickable(onClick = { model.overlay = Overlay.Palette(editing = web) },
                    onLongClick = { model.overlay = Overlay.Palette() }), contentAlignment = Alignment.Center) {
                Text(address, fontSize = 16.sp, fontWeight = if (!web) FontWeight.Medium else FontWeight.Bold,
                    color = if (!web) secondary else ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (controls != null && tab != null) {
                controls.trail?.let { BarButton(it, tab, live, embedded = true) }
            } else if (reload) ReloadButton(live, embedded = true)
        }
    }
}

@Composable
private fun Modifier.drawBehindProgress(page: LivePage?): Modifier {
    val progress by animateFloatAsState(if (page?.loading == true) (page.progress / 100f).coerceAtLeast(.04f) else 0f,
        tween(150), label = "Loading")
    return this.then(Modifier.drawBehind {
        if (progress > 0f) drawRect(Blue.copy(.17f), size = size.copy(width = size.width * progress))
    })
}

@Composable
private fun FindBar(page: LivePage) {
    val model = browser
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DisposableEffect(page) { onDispose { if (!page.destroyed) page.view.clearMatches() } }
    ActionSurface(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(54.dp)) {
        BasicTextField(text, {
            text = it
            if (it.isEmpty()) { page.view.clearMatches(); page.matches = 0 }
            else page.view.findAllAsync(it)
        }, Modifier.weight(1f).padding(start = 16.dp).focusRequester(focus).semantics { contentDescription = "Find on Page" },
            textStyle = TextStyle(color = ink, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(activeColor),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { page.view.findNext(true) }),
            decorationBox = { field -> Box { if (text.isEmpty()) Text("Find on Page", color = secondary); field() } })
        if (text.isNotEmpty()) Text(if (page.matches > 0) "${page.matchIndex}/${page.matches}" else "No matches",
            fontSize = 12.sp, maxLines = 1, color = if (page.matches > 0) Color(0xff3f9566) else secondary)
        Glyph(Icons.Rounded.KeyboardArrowUp, "Previous match", enabled = page.matches > 0) { page.view.findNext(false) }
        Glyph(Icons.Rounded.KeyboardArrowDown, "Next match", enabled = page.matches > 0) { page.view.findNext(true) }
        Glyph(Icons.Rounded.Close, "Done") { model.finding = false }
    }
}
