// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as AndroidIcon
import androidx.core.net.toUri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.R
import com.pauldavis.crest.model.*
import com.pauldavis.crest.web.*

@Composable
fun PageActions() {
    val model = browser
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        CompactBarEditor(model::dismiss)
        return
    }
    val live = LocalPages.current.current ?: return
    val tab = model.tab?.let { it.copy(url = live.displayedUrl(it), title = live.title.ifBlank { it.title }) } ?: return
    val context = LocalContext.current
    val host = Address.host(tab.url)
    val fill = if (dark) Charcoal else Paper
    val tile = if (dark) Color(0xff393832) else Color(0xfff0eee8)
    val zoom = tab.zoom ?: model.prefs.textZoom
    val enabled = (model.space.blockAds ?: model.prefs.blockAds) && host !in model.prefs.disabledSites
    val permissionSummary = when {
        model.privateMode -> "Blocked"
        !tab.url.startsWith("https://", true) -> "Blocked"
        model.profile.permissions.containsKey(SitePermissions.origin(tab.url)) -> "Custom"
        else -> "Ask"
    }
    val pinned = tab.placement == Placement.Pinned
    val safe = tab.url.startsWith("https://", true) && live.error == null && live.view.certificate != null
    val shortcuts = context.getSystemService(ShortcutManager::class.java)
    fun setZoom(next: Int) { model.editTab(tab.id) { it.copy(zoom = next.coerceIn(50, 250)) } }
    Sheet(model::dismiss, partial = true, fill = fill) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp).background(tile, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { TabMark(tab) }
                Column(Modifier.weight(1f).clickable { model.overlay = Overlay.Site }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(if (safe) Icons.Rounded.Lock else Icons.Rounded.Info, null, Modifier.size(14.dp), tint = secondary)
                        Text(host, Modifier.weight(1f, fill = false), style = display(19), color = if (dark) Paper else Ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = secondary)
                    }
                    Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = secondary)
                }
                Row(Modifier.clip(CircleShape).background(tile).clickable { model.overlay = Overlay.SpaceSwitcher }
                    .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpaceMark(model.space.look, 15.dp)
                    Text(model.space.label, Modifier.widthIn(max = 76.dp), color = secondary, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                @Composable
                fun RowScope.button(icon: ImageVector, title: String, click: () -> Unit) {
                    FilledTonalIconButton(click, Modifier.weight(1f).height(54.dp), shape = MaterialTheme.shapes.large,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = tile, contentColor = ink)) {
                        Icon(icon, title, Modifier.size(26.dp))
                    }
                }
                button(Icons.Rounded.Link, "Copy Link URL") { context.copyAddress(model, tab.url) }
                button(Icons.Outlined.Share, "Share") { context.shareAddress(model, tab.url, tab.label) }
                button(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin, if (pinned) "Unpin Tab" else "Pin Tab") {
                    model.editSpace { it.place(tab.id, if (pinned) Placement.Open else Placement.Pinned) }
                    model.dismiss()
                    model.tell(if (pinned) "Tab unpinned" else "Tab pinned")
                }
                button(Icons.AutoMirrored.Rounded.ManageSearch, "Find on Page") { model.dismiss(); model.finding = true }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(16.dp)).background(tile)
                .clickable { model.overlay = Overlay.Site }.padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(if (enabled) Blue else secondary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(19.dp), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text("Ads and trackers", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 19.sp)
                    Text(if (!enabled) "Off" else if (model.prefs.strictBlocking) "Strict" else "Balanced",
                        fontSize = 12.sp, lineHeight = 14.sp, color = actionColor)
                }
                if (live.blocked > 0) Foot("${live.blocked} blocked")
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = secondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                @Composable
                fun RowScope.mode(title: String, icon: ImageVector, state: Boolean, available: Boolean = true, click: () -> Unit) {
                    Column(Modifier.weight(1f).heightIn(min = 96.dp).clip(RoundedCornerShape(16.dp)).background(tile)
                        .clickable(role = Role.Button, enabled = available, onClick = click)
                        .padding(11.dp).alpha(if (available) 1f else .32f)) {
                        Icon(icon, null, Modifier.size(28.dp).background(ink.copy(.04f), CircleShape).padding(5.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(title, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (state) "On" else "Off", fontSize = 12.sp, lineHeight = 15.sp, color = secondary)
                    }
                }
                mode("Reader", Icons.AutoMirrored.Outlined.Article, false, model.prefs.javaScript && live.error == null) { model.overlay = Overlay.Reader }
                mode("Translate", Icons.Outlined.Translate, false, !model.privateMode && model.prefs.javaScript && live.language.isNotEmpty() &&
                    live.language != androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language && android.os.Build.VERSION.SDK_INT >= 31) { model.overlay = Overlay.Translate }
                mode("Desktop Site", Icons.Outlined.DesktopWindows, tab.desktop) {
                    model.editTab(tab.id) { it.copy(desktop = !it.desktop) }; model.dismiss()
                }
            }
            Group(fill = tile) {
                Option("Zoom", Icons.Rounded.TextFields, trailing = {
                    Row(Modifier.clip(CircleShape).background(ink.copy(.055f)), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Icons.Rounded.Remove, "Zoom Out", size = 36.dp, glyph = 18.dp, enabled = zoom > 50) { setZoom(zoom - 10) }
                        Text("$zoom%", Modifier.clickable { setZoom(100) }.padding(5.dp), fontWeight = FontWeight.SemiBold)
                        Glyph(Icons.Rounded.Add, "Zoom In", size = 36.dp, glyph = 18.dp, enabled = zoom < 250) { setZoom(zoom + 10) }
                    }
                })
                Option("Permissions", Icons.Outlined.PanTool, value = permissionSummary, chevron = true) { model.overlay = Overlay.Site }
                Option("Site Data", Icons.Outlined.Storage, chevron = true) { model.overlay = Overlay.Site }
                Option("Connection", Icons.Outlined.Lock, value = if (safe) "Secure" else "Details", chevron = true) { model.overlay = Overlay.Site }
            }
            Group(fill = tile) {
                Option(if (tab.placement == Placement.Saved) "Move to Open Tabs" else "Save Tab", Icons.Outlined.BookmarkBorder) {
                    model.editSpace { it.place(tab.id, if (tab.placement == Placement.Saved) Placement.Open else Placement.Saved) }
                    model.dismiss()
                }
                Option("Tab Actions", Icons.Outlined.Tab, chevron = true) { model.overlay = Overlay.TabActions(tab.id) }
                Option("Copy as Markdown", Icons.Rounded.ContentCopy) { context.copyAddress(model, tab.url, tab.label) }
                Option("Print or Save PDF", Icons.Outlined.Print) {
                    context.printPage(model, live, tab.label)
                }
                if (!model.privateMode && shortcuts.isRequestPinShortcutSupported) {
                    Option("Add to Home Screen", Icons.AutoMirrored.Outlined.AddToHomeScreen) {
                        val shortcut = ShortcutInfo.Builder(context, tab.id).setShortLabel(tab.label.take(50))
                            .setIcon(AndroidIcon.createWithResource(context, R.drawable.crest))
                            .setIntent(Intent(Intent.ACTION_VIEW, tab.url.toUri(), context, MainActivity::class.java)).build()
                        model.dismiss()
                        shortcuts.requestPinShortcut(shortcut, null)
                    }
                }
                if (!LocalWindowPlan.current.wide) {
                    Option("Customize Toolbar", Icons.Outlined.Tune) { editing = true }
                    Line()
                    Option("Hide Toolbar", Icons.Outlined.Fullscreen) { model.collapsed = true; model.dismiss() }
                }
                Option("Show History", Icons.Outlined.History) { model.overlay = Overlay.Library(LibraryPage.History) }
                Option("Downloads", Icons.Outlined.Download) { model.overlay = Overlay.Library(LibraryPage.Downloads) }
                Option("Settings", Icons.Outlined.Settings) { model.overlay = Overlay.Settings() }
            }
        }
    }
}

@Composable
fun SiteData() {
    val model = browser
    val pool = LocalPages.current
    val live = pool.current ?: return
    val page = live.view
    val host = model.tab?.let { Address.host(live.displayedUrl(it)) }.orEmpty()
    val cert = if (live.error == null) page.certificate else null
    val enabled = model.space.blockAds ?: model.prefs.blockAds
    var confirm by remember { mutableStateOf(false) }
    MenuSheet(host, model::dismiss) {
        Group("Connection") {
            Option(if (cert == null) "Connection Details Unavailable" else "Connection Secure",
                if (cert == null) Icons.Outlined.Info else Icons.Outlined.Lock,
                detail = cert?.let { "Issued to ${it.issuedTo.cName}\nIssued by ${it.issuedBy.oName}\nValid until ${it.validNotAfterDate}" })
        }
        Group("Ads and trackers", "Blocking uses Crest’s local list. Changes reload this page.") {
            Toggle("Block on $host", enabled && host !in model.prefs.disabledSites, "${live.blocked} blocked on this page", enabled) { block ->
                model.preferences { it.copy(disabledSites = if (block) it.disabledSites - host else it.disabledSites + host) }
                page.post { if (!live.destroyed) page.reload() }
            }
            Option("Ad Blocking", Icons.Outlined.Shield, chevron = true) { model.overlay = Overlay.Settings(Panel.Blocking) }
        }
        val origin = SitePermissions.origin(live.address)
        Group("Permissions", when {
            model.privateMode -> "Site access is blocked in Private Browsing."
            origin == null || cert == null -> "Site access requires a secure connection."
            else -> "These choices apply to future requests from $origin. Android also controls device permissions."
        }) {
            if (!model.privateMode && origin != null && cert != null) {
                OriginControls(model.profile, origin)
                Line()
            }
            Option("Privacy & Permissions", Icons.Outlined.PanTool, chevron = true) { model.overlay = Overlay.Settings(Panel.Privacy) }
        }
        Group("Site Data") {
            Option("Clear Site Data and Reload", Icons.Outlined.Delete, color = MaterialTheme.colorScheme.error) { confirm = true }
            Option("Reload from Origin", Icons.Rounded.Refresh) {
                page.clearCache(true); page.reload(); model.dismiss()
            }
        }
        Group {
            Option("Back to Page Actions", Icons.AutoMirrored.Rounded.ArrowBack) { model.overlay = Overlay.PageActions }
        }
    }
    if (confirm) Confirm("Clear Site Data?", "Remove cookies and stored website data for $host? You may be signed out.",
        "Clear", { confirm = false }) {
        confirm = false
        pool.clear(live.profile, host) { if (!live.destroyed) page.reload() }
        model.dismiss()
    }
}

@Composable
fun NavigationHistory(forward: Boolean) {
    val model = browser
    val page = LocalPages.current.current?.view ?: return
    val list = remember { page.copyBackForwardList() }
    val indices = if (forward) (list.currentIndex + 1 until list.size) else (list.currentIndex - 1 downTo 0)
    MenuSheet(if (forward) "Forward" else "Back", model::dismiss) {
        Group {
            if (indices.isEmpty()) Option(if (forward) "No Later Pages" else "No Earlier Pages", enabled = false)
            indices.forEach { index ->
                val item = list.getItemAtIndex(index)
                Option(item.title.orEmpty().ifBlank { item.url }, Icons.Outlined.Language, Address.host(item.url)) {
                    page.goBackOrForward(index - list.currentIndex); model.dismiss()
                }
            }
            Line()
            Option("Show Full History", Icons.Outlined.History) { model.overlay = Overlay.Library(LibraryPage.History) }
        }
    }
}
