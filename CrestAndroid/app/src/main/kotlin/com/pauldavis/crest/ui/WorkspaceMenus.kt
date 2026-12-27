// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.web.LocalPages

fun Context.copyAddress(model: BrowserModel, url: String, label: String? = null) {
    val text = Address.forCopy(url, model.prefs.clearTracking, label)
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link", text))
    model.dismiss()
    model.tell("Link copied")
}

fun Context.shareAddress(model: BrowserModel, url: String, title: String) {
    val link = Address.forCopy(url, model.prefs.clearTracking)
    model.dismiss()
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, link), "Share Link"))
}

@Composable
fun BrowserOverlays(overlay: Overlay) {
    val model = browser
    val missing = when (overlay) {
        is Overlay.TabActions -> model.space.tab(overlay.id) == null
        is Overlay.FolderActions -> model.space.folders.none { it.id == overlay.id }
        is Overlay.SpaceEditor -> model.session.spaces.none { it.id == overlay.id }
        else -> false
    }
    if (missing) {
        LaunchedEffect(overlay) { if (model.overlay == overlay) model.dismiss() }
        return
    }
    when (overlay) {
        Overlay.Selection -> SelectionMenu()
        is Overlay.SplitActions -> SplitMenu(overlay.id)
        is Overlay.FolderActions -> model.space.folders.find { it.id == overlay.id }?.let { FolderMenu(it) }
        is Overlay.TabActions -> model.space.tab(overlay.id)?.let { TabMenu(it) }
        is Overlay.SpaceEditor -> model.session.spaces.find { it.id == overlay.id }?.let { space ->
            Sheet(model::dismiss) {
                Header("Space appearance", model::dismiss)
                Column(Modifier.fillMaxWidth().fillMaxHeight(.95f).verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                    SpaceEditor(space, customization = true)
                }
            }
        }
        Overlay.New -> NewMenu()
        Overlay.SpaceSwitcher -> SpaceSwitcher()
        Overlay.PageActions -> PageActions()
        is Overlay.Library -> Library(overlay.page)
        is Overlay.Peek -> Peek(overlay)
        is Overlay.PagePrompt -> PagePrompt(overlay)
        Overlay.Reader -> ReaderSheet()
        Overlay.Translate -> TranslationSheet()
        Overlay.Site -> SiteData()
        Overlay.BackHistory, Overlay.ForwardHistory -> NavigationHistory(overlay == Overlay.ForwardHistory)
        is Overlay.Settings -> if (!LocalWindowPlan.current.wide) SettingsContent(overlay)
        is Overlay.Palette -> Unit // Drawn inline by BrowserWindow for keyboard and focus handling.
    }
}

@Composable
private fun NewMenu() {
    val model = browser
    val space = model.space
    var folder by remember { mutableStateOf<Placement?>(null) }
    MenuSheet("New", model::dismiss) {
        Group {
            Option("New Tab", Icons.Outlined.AddBox) { model.overlay = Overlay.Palette() }
            Option("New Folder", Icons.Outlined.CreateNewFolder) { folder = Placement.Saved }
            Option("New Open Tabs Folder", Icons.Outlined.FolderOpen) { folder = Placement.Open }
        }
        Group {
            Option("New Space", Icons.Rounded.Add) { model.update { it.addSpace() }; model.showTabs() }
            Option("Add Sub-Space", Icons.Rounded.SubdirectoryArrowRight) {
                model.update { it.addSpace(space.id) }
                model.showTabs()
            }
            Option("Space appearance", Icons.Outlined.Palette) { model.overlay = Overlay.SpaceEditor(space.id) }
            Option("Manage Spaces", Icons.Rounded.GridView) { model.overlay = Overlay.Settings(Panel.Spaces) }
        }
    }
    folder?.let { section -> NewFolder(space, section) { folder = null } }
}

@Composable
private fun NewFolder(space: Space, section: Placement, dismiss: () -> Unit) {
    val model = browser
    Prompt("New Folder", "", "Folder name", dismiss, "Create") { name ->
        model.editSpace(space.id) { it.copy(folders = it.folders + Folder(name = name, placement = section)) }
        dismiss()
        model.showTabs()
    }
}

private class SpacePopupPosition(private val top: Int, private val end: Int, private val safe: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                                   popupContentSize: IntSize): IntOffset {
        // Follow the physical trailing edge of the button, even on a left-hand pane.
        val left = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width + end
            else anchorBounds.left - end
        val y = anchorBounds.top - top
        return IntOffset(left.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)),
            y.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height - safe)))
    }
}

/** Anchor the menu to the Space row so it also lands on the correct side of a fold. */
@Composable
fun SpaceMenuButton(space: Space) {
    val model = browser
    var expanded by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(false) }
    val look = space.look
    val base = rgb(look.colors.first())
    val tone = lerp(base, rgb(look.colors.last()), .22f)
    val surface = lerp(MaterialTheme.colorScheme.surfaceContainerHigh, tone, if (look.isDark) .83f else .43f)
    val fg = MaterialTheme.colorScheme.onSurface
    val shape = MaterialTheme.shapes.large
    Box {
        Glyph(Icons.Rounded.MoreHoriz, "Space actions", longPress = { model.overlay = Overlay.SpaceEditor(space.id) }) {
            expanded = true
        }
        // Popup windows clip their own elevation. Draw a shadow on an inset child with
        // room for the full penumbra on all four sides, including below the last row.
        val density = LocalDensity.current
        val plan = LocalWindowPlan.current
        val viewport = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
        val menuHeight = if (plan.layout == Layout.Tabletop) (plan.sidebar - 98f).coerceAtLeast(134f).dp
            else with(density) { (LocalWindowInfo.current.containerSize.height.toDp() - 132.dp).coerceAtLeast(124.dp) }
        val menuWidth = minOf(if (plan.wide && plan.layout != Layout.Tabletop) plan.tabListWidth.dp - 44.dp else viewport - 42.dp, 258.dp)
        val position = remember(density) { with(density) {
            SpacePopupPosition(14.dp.roundToPx(), 12.dp.roundToPx(), 8.dp.roundToPx())
        } }
        if (expanded) Popup(position, onDismissRequest = { expanded = false }, properties = PopupProperties(focusable = true)) {
            Surface(Modifier.padding(start = 22.dp, top = 14.dp, end = 20.dp, bottom = 30.dp)
                .width(menuWidth.coerceAtLeast(160.dp)).heightIn(max = menuHeight), shape = shape, color = surface, contentColor = fg,
                shadowElevation = 6.dp) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                @Composable
                fun item(title: String, image: ImageVector, available: Boolean = true, action: () -> Unit) {
                    DropdownMenuItem(text = { Text(title, style = MaterialTheme.typography.bodyLarge) },
                        onClick = { expanded = false; action() }, enabled = available,
                        leadingIcon = { Icon(image, null, Modifier.size(21.dp)) },
                        colors = MenuDefaults.itemColors(textColor = fg, leadingIconColor = fg,
                            disabledTextColor = fg.copy(.34f), disabledLeadingIconColor = fg.copy(.34f)),
                        contentPadding = PaddingValues(horizontal = 17.dp))
                }
                item("New Tab", Icons.Outlined.AddBox) { model.overlay = Overlay.Palette() }
                item("New Folder", Icons.Outlined.CreateNewFolder) { folder = true }
                val open = space.folders.any { it.expanded }
                item(if (open || space.folders.isEmpty()) "Collapse All Folders" else "Expand All Folders",
                    Icons.Rounded.UnfoldLess, space.folders.isNotEmpty()) {
                    model.editSpace(space.id) { it.copy(folders = it.folders.map { f -> f.copy(expanded = !open) }) }
                }
                item("Show History", Icons.Rounded.History) { model.overlay = Overlay.Library(LibraryPage.History) }
                if (!model.privateMode) item("Autofill", Icons.Rounded.Key) { model.overlay = Overlay.Settings(Panel.Autofill) }
                item("Settings", Icons.Outlined.Settings) { model.overlay = Overlay.Settings() }
                if (model.prefs.tidy) item("Tidy Open Tabs", Icons.Rounded.AutoAwesome) {
                    val tidy = space.tidy()
                    if (tidy == space) model.tell("Open two tabs from the same site to group them.")
                    else model.editSpace(space.id) { tidy }
                }
                if (space.tabs.any { it.kind == Kind.Web }) item("Select Tabs", Icons.Rounded.Checklist) { model.startSelection() }
                item("Clear Other Tabs", Icons.Rounded.Inventory2) { model.clean(false) }
                item("Clear All Tabs", Icons.Rounded.ClearAll) { model.clean(true) }
                }
            }
        }
    }
    if (folder) NewFolder(space, Placement.Saved) { folder = false }
}

@Composable
private fun SpaceSwitcher() {
    val model = browser
    MenuSheet("Spaces", model::dismiss) {
        Group {
            model.session.orderedSpaces.forEach { space ->
                Row(Modifier.padding(start = if (space.parentId != null) 22.dp else 0.dp)) {
                    Option(space.label, leading = { SpaceMark(space.look, 32.dp) }, trailing = {
                        if (model.space.id == space.id) Icon(Icons.Rounded.Check, "Selected", tint = activeColor)
                        Glyph(Icons.Rounded.Edit, "Edit " + space.label, glyph = 18.dp, tint = secondary) {
                            model.overlay = Overlay.SpaceEditor(space.id)
                        }
                    }, longPress = { model.overlay = Overlay.SpaceEditor(space.id) }) { model.showSpace(space.id) }
                }
            }
        }
        Group {
            Option("New Space", Icons.Rounded.Add, color = actionColor) { model.update { it.addSpace() }; model.showTabs() }
            Option("Add Sub-Space", Icons.Rounded.SubdirectoryArrowRight, color = actionColor) {
                model.update { it.addSpace(model.space.id) }; model.showTabs()
            }
            Option("Manage Spaces", Icons.Rounded.GridView) { model.overlay = Overlay.Settings(Panel.Spaces) }
        }
    }
}

@Composable
private fun FolderMenu(folder: Folder) {
    val model = browser
    var prompt by remember { mutableStateOf("") }
    fun update(change: (Folder) -> Folder) {
        model.editSpace { it.changeFolder(folder.id, change) }
        model.dismiss()
    }
    MenuSheet(folder.name, model::dismiss) {
        Group {
            Option("Rename Folder", Icons.Outlined.Edit) { prompt = "Rename Folder" }
            Option("Change Icon", Icons.Outlined.EmojiEmotions) { prompt = "Change Icon" }
            if (!folder.isGroup) Option("New Nested Folder", Icons.Outlined.CreateNewFolder) { prompt = "New Nested Folder" }
            Option(if (folder.expanded) "Collapse Folder" else "Expand Folder", Icons.Rounded.UnfoldMore) {
                update { it.copy(expanded = !it.expanded) }
            }
            val siblings = model.space.folders.filter { it.parentId == folder.parentId && it.placement == folder.placement }
            val index = siblings.indexOf(folder)
            fun move(direction: Int) {
                model.editSpace { it.shiftFolder(folder.id, direction) }
                model.dismiss()
            }
            Option("Move Up", Icons.Rounded.ArrowUpward, enabled = index > 0) { move(-1) }
            Option("Move Down", Icons.Rounded.ArrowDownward, enabled = index >= 0 && index < siblings.lastIndex) { move(1) }
            if (folder.parentId != null) Option("Move Out of Folder", Icons.AutoMirrored.Rounded.DriveFileMove) {
                model.editSpace { it.liftFolder(folder.id) }
                model.dismiss()
            }
        }
        Group("Color") {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(Blue, Sky, Butter, Sage, Coral, Color(0xff9959ca)).forEach { color ->
                    Box(Modifier.size(36.dp).background(color, CircleShape).clip(CircleShape)
                        .clickable { update { it.copy(tint = color.toArgb() and 0xffffff) } })
                }
            }
        }
        Group {
            Option("Ungroup", Icons.Rounded.FolderDelete, "Keep tabs and nested folders", color = MaterialTheme.colorScheme.error) {
                model.editSpace { it.ungroup(folder.id) }
                model.dismiss()
            }
        }
    }
    if (prompt.isNotBlank()) Prompt(prompt, if (prompt == "Rename Folder") folder.name else "",
        if (prompt == "Change Icon") "Emoji" else "Folder name", { prompt = "" }) { text ->
        when (prompt) {
            "Rename Folder" -> update { it.copy(name = text) }
            "Change Icon" -> update { it.copy(emoji = text.take(6)) }
            else -> {
                model.editSpace { s ->
                    s.changeFolder(folder.id) { it.copy(expanded = true) }.let {
                        it.copy(folders = it.folders + Folder(name = text, parentId = folder.id, placement = folder.placement))
                    }
                }
                model.dismiss()
            }
        }
    }
}

@Composable
private fun TabMenu(tab: Tab) {
    val model = browser
    val pages = LocalPages.current
    val context = LocalContext.current
    val space = model.space
    val web = tab.kind == Kind.Web
    var prompt by remember { mutableStateOf("") }
    var submenu by remember { mutableStateOf("") }
    val live = pages.get(tab.id)
    LaunchedEffect(live) { if (live?.view?.isAttachedToWindow == true) live.thumbnail() }
    val preview = live?.preview
    fun place(placement: Placement, folder: String? = null) {
        model.editSpace { it.place(tab.id, placement, folder) }
        model.dismiss()
    }
    if (tab.kind == Kind.Settings) {
        MenuSheet("Settings", model::dismiss) {
            Option("Close Tab", Icons.Rounded.Close) { model.close(tab.id) }
        }
        return
    }
    TabContextMenu(tab, preview, submenu.isEmpty()) {
        if (submenu.isNotEmpty()) {
            Group {
                Option("Back", Icons.AutoMirrored.Rounded.ArrowBack) { submenu = "" }
                Line()
                when (submenu) {
                    "Group", "Current", "Saved" -> {
                        val group = submenu == "Group"
                        val section = if (submenu == "Saved") Placement.Saved else Placement.Open
                        Option(if (group) "New Group" else "New Folder", if (group) Icons.Rounded.Layers else Icons.Outlined.CreateNewFolder) {
                            prompt = if (group) "New Group" else "New Folder"
                        }
                        if (section == Placement.Saved) Option("Saved Tabs", Icons.Outlined.BookmarkBorder) { place(Placement.Saved) }
                        space.folders.filter { it.placement == section && it.isGroup == group }.forEach { f ->
                            Option(f.name, if (group) Icons.Rounded.Layers else Icons.Outlined.Folder, enabled = tab.folderId != f.id) {
                                model.editSpace { it.fileTab(tab.id, f) }
                                model.dismiss()
                            }
                        }
                    }
                    "Split" -> space.tabs.filter { space.canSplit(tab.id, it.id) }.distinctBy { it.splitId ?: it.id }.forEach { other ->
                        Option(other.label, detail = Address.display(other.url), leading = { TabMark(other) }) {
                            model.joinSplit(tab.id, other.id)
                        }
                    }
                    "Space" -> model.session.orderedSpaces.filter { it.id != space.id }.forEach { target ->
                        Option(target.label, leading = { SpaceMark(target.look, 26.dp) }) {
                            model.update { it.moveTab(tab.id, target.id) }
                            if (model.prefs.followMoved) model.showSpace(target.id) else model.dismiss()
                        }
                    }
                }
            }
        } else {
            Group {
                if (web) {
                    Option("Copy Link URL", Icons.Outlined.Link) { context.copyAddress(model, tab.url) }
                    Line()
                }
                Option("Rename Tab…", Icons.Outlined.Edit) { prompt = "Rename Tab" }
                Line()
                if (web) Option("Pull New Icon", Icons.Rounded.Refresh, enabled = pages.get(tab.id) != null) {
                    model.editTab(tab.id) { it.copy(emoji = null) }
                    pages.get(tab.id)?.view?.reload()
                    model.dismiss()
                }
                Option("Clear Icon", Icons.Outlined.Cancel, enabled = tab.emoji != null || tab.id in pages.favicons) {
                    model.editTab(tab.id) { it.copy(emoji = null) }
                    pages.favicons.remove(tab.id)
                    model.dismiss()
                }
                Option("Change Icon…", Icons.Outlined.EmojiEmotions) { prompt = "Change Icon" }
                Line()
                if (tab.placement != Placement.Pinned) Option("Pin Tab", Icons.Outlined.PushPin) { place(Placement.Pinned) }
                if (tab.placement != Placement.Saved) Option("Save Tab", Icons.Outlined.BookmarkBorder) { place(Placement.Saved) }
                if (tab.placement != Placement.Open) Option("Move to Open Tabs", Icons.Outlined.Tab) { place(Placement.Open) }
                if (tab.placement == Placement.Open) {
                    Option("Add to Group", Icons.Rounded.Layers, chevron = true) { submenu = "Group" }
                    Option("Add to Current Tabs Folder", Icons.Outlined.CreateNewFolder, chevron = true) { submenu = "Current" }
                }
                Option("Save in Folder", Icons.Outlined.Folder, chevron = true) { submenu = "Saved" }
                if (tab.folderId != null) Option("Remove from Folder", Icons.Outlined.FolderOff) { place(tab.placement) }
                if (model.session.spaces.size > 1) Option("Move to Space", Icons.Outlined.GridView, chevron = true) { submenu = "Space" }
                if (web && space.cards(tab.id).size < 4) Option("Add to Split View", Icons.Outlined.ViewWeek, chevron = true,
                    enabled = space.tabs.any { space.canSplit(tab.id, it.id) }) { submenu = "Split" }
                if (tab.splitId != null) {
                    val cards = space.cards(tab.id)
                    val index = cards.indexOf(tab)
                    Option("Move Left", Icons.AutoMirrored.Rounded.ArrowBack, enabled = index > 0) {
                        model.editSpace { it.moveCard(tab.id, -1) }; model.dismiss()
                    }
                    Option("Move Right", Icons.AutoMirrored.Rounded.ArrowForward, enabled = index < cards.lastIndex) {
                        model.editSpace { it.moveCard(tab.id, 1) }; model.dismiss()
                    }
                    if (cards.size > 2) Option("Remove from Split View", Icons.Rounded.Tab) {
                        model.editSpace { it.separate(tab.id, all = false) }; model.dismiss()
                    }
                    Option("Separate Tabs", Icons.Rounded.ViewStream) {
                        model.editSpace { it.separate(tab.id, all = true) }; model.dismiss()
                    }
                }
            }
            Group {
                if (web) Option("Add to Selection", Icons.Outlined.AddCircle) { model.startSelection(setOf(tab.id)) }
                if (web) Option("Share", Icons.Outlined.Share) { context.shareAddress(model, tab.url, tab.label) }
                if (web) Option("Duplicate Tab", Icons.Outlined.ContentCopy) { model.addTab(Tab.web(tab.url, tab.title)) }
                if (web) Option(if (tab.keepLoaded) "Stop Keeping Loaded" else "Keep Loaded",
                    if (tab.keepLoaded) Icons.Outlined.LockOpen else Icons.Outlined.Lock) {
                    model.editTab(tab.id) { it.copy(keepLoaded = !it.keepLoaded) }
                    model.dismiss()
                }
                if (!tab.asleep && (web || tab.placement != Placement.Open)) {
                    Option("Unload Tab", Icons.Rounded.Remove) { model.unload(tab.id) }
                }
                Option(if (tab.placement == Placement.Open) "Close Tab" else "Remove Tab", Icons.Rounded.Close,
                    color = MaterialTheme.colorScheme.error) { model.close(tab.id) }
            }
        }
    }
    if (prompt.isNotEmpty()) Prompt(prompt, if (prompt == "Rename Tab") tab.label else "",
        if (prompt == "Change Icon") "Emoji" else "Name", { prompt = "" }) { text ->
        when (prompt) {
            "Rename Tab" -> model.editTab(tab.id) { it.copy(alias = text) }
            "Change Icon" -> model.editTab(tab.id) { it.copy(emoji = text.take(6)) }
            else -> {
                val f = Folder(name = text, placement = if (submenu == "Saved") Placement.Saved else Placement.Open, isGroup = submenu == "Group")
                model.editSpace { it.copy(folders = it.folders + f).fileTab(tab.id, f) }
            }
        }
        model.dismiss()
    }
}

@Composable
private fun TabContextMenu(tab: Tab, preview: ImageBitmap?, root: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val model = browser
    val base = rgb(model.space.look.colors.last())
    val surface = lerp(MaterialTheme.colorScheme.surfaceContainerHigh, base, if (dark) .22f else .09f)
    val shape = MaterialTheme.shapes.large
    val imageShape = RoundedCornerShape(16.dp)
    Dialog(model::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() },
            indication = null, onClick = model::dismiss).foldPane(onSidebar = true).safeDrawingPadding().padding(vertical = 24.dp, horizontal = 24.dp),
            contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 336.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.fillMaxWidth().shadow(11.dp, shape).background(formColor, shape)
                    .clip(shape).clickable { model.select(tab.id) }.padding(7.dp)) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TabMark(tab, 20.dp)
                        Column(Modifier.weight(1f)) {
                            Text(tab.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            if (tab.url.isNotBlank()) Foot(Address.display(tab.url), size = 12)
                        }
                        Glyph(Icons.Rounded.Close, "Dismiss menu", size = 32.dp, glyph = 18.dp, click = model::dismiss)
                    }
                    val plan = LocalWindowPlan.current
                    val height = if (plan.layout == Layout.Tabletop) plan.sidebar.dp
                        else with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
                    if (preview != null && root && height > 500.dp) Image(preview, "Tab preview",
                        Modifier.fillMaxWidth().height(minOf(184.dp, height * .205f))
                        .clip(imageShape), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                }
                Surface(Modifier.widthIn(max = 302.dp).fillMaxWidth().weight(1f, fill = false),
                    shadowElevation = 6.dp, shape = shape, color = surface, contentColor = ink) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 7.dp)) {
                    CompositionLocalProvider(LocalMenuFill provides Color.Transparent) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
                    }
                    }
                }
            }
        }
    }
}
