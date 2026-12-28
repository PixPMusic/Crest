// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.Environment
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.Gson
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.web.*
import java.io.File

@Composable
internal fun PagePrompt(prompt: Overlay.PagePrompt) {
    when (prompt) {
        is Overlay.Link -> LinkMenu(prompt.url)
        is Overlay.OpenApp -> {
            val model = browser
            val pool = LocalPages.current
            val link = prompt.link
            PaneAlert(model::dismiss, title = { Heading("${link.actionLabel}?", 22) }, text = {
                Text(if (model.privateMode) "This will send the ${link.description} link outside Private Browsing."
                    else "This page wants to open a ${link.description} link in another app.")
            }, confirmButton = {
                TextButton({ pool.respondToAppLink(prompt, open = true) }) { Text(link.actionLabel) }
            }, dismissButton = {
                TextButton({ pool.respondToAppLink(prompt, open = false) }) {
                    Text(if (link.fallback != null) "Stay in Crest" else "Cancel")
                }
            }, forPage = true)
        }
        is Overlay.DownloadRequest -> DownloadPrompt(prompt)
    }
}

@Composable
fun LinkMenu(url: String) {
    val model = browser
    val context = LocalContext.current
    MenuSheet(Address.display(url), model::dismiss) {
        Group {
            Option("Open in Peek", Icons.Outlined.Preview, detail = url) { model.overlay = Overlay.Peek(url) }
            Option("Open in New Tab", Icons.Outlined.AddBox) { model.addTab(Tab.web(url), focus = model.prefs.followNewTabs) }
            if (model.prefs.followNewTabs) {
                Option("Open in Background", Icons.Outlined.Tab) { model.addTab(Tab.web(url), focus = false) }
            } else {
                Option("Open and Switch to Tab", Icons.Outlined.Tab) { model.addTab(Tab.web(url)) }
            }
            if (model.tab?.kind == Kind.Web && model.space.cards(model.tab!!.id).size < 4) Option("Open in Split View", Icons.Outlined.ViewWeek) {
                val current = model.tab!!.id
                val other = Tab.web(url)
                model.joinSplit(current, other.id, link = other)
            }
            Option("Save Tab", Icons.Outlined.BookmarkBorder) {
                model.addTab(Tab.web(url).copy(placement = Placement.Saved, root = url), false)
            }
        }
        Group {
            Option("Copy Link URL", Icons.Outlined.Link) { context.copyAddress(model, url) }
            Option("Share Link", Icons.Outlined.Share) { context.shareAddress(model, url, Address.display(url)) }
            if (!model.privateMode) Option("Download Linked File", Icons.Outlined.Download) {
                model.showPagePrompt(Overlay.DownloadRequest(url, android.webkit.URLUtil.guessFileName(url, null, null), null))
            }
        }
    }
}

@Composable
fun Peek(request: Overlay.Peek) {
    val model = browser
    val pool = LocalPages.current
    val context = LocalContext.current
    val tab = request.tab
    val current = pool.get(tab.id)
    val address = current?.address?.takeIf(Address::isWeb) ?: tab.url
    val hasAddress = Address.isWeb(address)
    var expanded by remember { mutableStateOf(false) }
    var pickSpace by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    fun record(): Tab? {
        val live = pool.get(tab.id)
        val url = live?.address?.takeIf(Address::isWeb) ?: tab.url.takeIf(Address::isWeb) ?: return null
        return tab.copy(url = url,
            title = live?.title?.ifBlank { tab.title } ?: tab.title)
    }
    fun closeWindow(reason: String = "Closed") {
        if (model.overlay !== request) return
        if (request.external && !model.privateMode && request.prompt == null) {
            record()?.let { entry ->
                val archived = Archived(entry, reason = reason)
                model.editSpace { it.copy(archive = listOf(archived) + it.archive) }
            }
        }
        model.dismiss()
    }
    fun keep() {
        if (model.overlay !== request) return
        val page = pool.get(tab.id)
        if (page == null || page.spaceId != model.space.id || page.profile != pool.profileName(model.space)) {
            model.navigate(address)
            return
        }
        model.addTab(record() ?: return)
        if (model.tab?.id == tab.id) page.promote()
    }
    val prompt = request.prompt
    LaunchedEffect(request, model.prefs.quickArchive) {
        val hours = model.prefs.quickArchive
        if (prompt != null || !request.external || hours <= 0 || model.privateMode) return@LaunchedEffect
        val timeout = hours * 3_600_000L
        val started = now()
        do {
            val remaining = timeout - (now() - maxOf(started, model.lastInteraction))
            if (remaining <= 0) break
            kotlinx.coroutines.delay(remaining)
        } while (true)
        if (!model.privateMode) closeWindow("Automatic")
    }
    Dialog(onDismissRequest = { closeWindow() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.22f))
            .clickable { closeWindow() }.foldPane(onSidebar = false).statusBarsPadding().navigationBarsPadding(),
            contentAlignment = Alignment.Center) {
            AnimatedVisibility(shown, enter = scaleIn(tween(if (model.prefs.reduceMotion) 0 else model.prefs.peekTime),
                initialScale = .88f) + fadeIn()) {
                Column(Modifier.fillMaxWidth(if (expanded) 1f else .94f).fillMaxHeight(if (expanded) 1f else .84f)
                    .shadow(20.dp, RoundedCornerShape(28.dp)).background(formColor).clickable(enabled = false) {}) {
                    Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Icons.Rounded.Close, "Close") { closeWindow() }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Address.display(address), maxLines = 1, fontWeight = FontWeight.Bold, overflow = TextOverflow.Ellipsis)
                            Foot(if (request.external) "Quick Window" else "Peek", size = 11)
                        }
                        Glyph(if (expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "Resize") { expanded = !expanded }
                    }
                    if (current?.loading == true) LinearProgressIndicator(progress = { current.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    WebContent(tab, Modifier.fillMaxWidth().weight(1f), transient = true)
                    Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Back", enabled = current?.canBack == true) { current?.view?.goBack() }
                        Glyph(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Forward", enabled = current?.canForward == true) { current?.view?.goForward() }
                        Glyph(Icons.Rounded.Refresh, "Reload") { current?.view?.reload() }
                        Glyph(Icons.Outlined.Share, "Share", enabled = hasAddress) {
                            record()?.let { context.shareAddress(model, it.url, it.title) }
                        }
                        Box {
                            Glyph(Icons.AutoMirrored.Outlined.OpenInNew, "Open in Space", enabled = hasAddress) { pickSpace = true }
                            DropdownMenu(pickSpace, { pickSpace = false }) {
                                model.session.orderedSpaces.forEach { space ->
                                    DropdownMenuItem(text = { Text(space.label) }, leadingIcon = { SpaceMark(space.look, 24.dp) }, onClick = {
                                        pickSpace = false
                                        val target = record() ?: return@DropdownMenuItem
                                        if (model.prefs.rememberRoute && request.external) model.preferences { prefs ->
                                            val host = Address.host(target.url)
                                            prefs.copy(routes = prefs.routes.filterNot { it.host == host } + Route(host, space.id))
                                        }
                                        if (space.id == model.space.id) keep() else {
                                            model.showSpace(space.id)
                                            model.navigate(target.url)
                                        }
                                    })
                                }
                            }
                        }
                        TextButton(::keep, enabled = hasAddress) { Text("Keep Tab") }
                    }
                }
            }
        }
        if (prompt != null) PagePrompt(prompt)
    }
}

@Composable
fun ReaderSheet() {
    val model = browser
    val page = LocalPages.current.current ?: return
    val prefs = model.prefs
    var text by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(false) }
    val shade = prefs.readerTheme == "Night"
    val background = when (prefs.readerTheme) { "Night" -> Cinder; "White" -> Color.White; else -> Cream }
    LaunchedEffect(page) {
        // Read visible text only. No JS interface or HTML from the page is installed in the app.
        page.view.evaluateJavascript(
            "(function(){const root=document.querySelector('article,main,[role=main]')||document.body;return root ? root.innerText.slice(0,250000) : ''})()"
        ) { raw -> text = runCatching { Gson().fromJson(raw, String::class.java) }.getOrNull().orEmpty() }
    }
    Tone(shade) {
        Sheet(model::dismiss, fill = background) {
            Header("Reader", model::dismiss, back = model::dismiss, end = {
                Glyph(Icons.Rounded.TextFields, "Reader settings") { controls = !controls }
            })
            if (controls) Column(Modifier.padding(horizontal = 16.dp)) {
                Segments(listOf("White","Paper","Night"), prefs.readerTheme, { it }) { value -> model.preferences { it.copy(readerTheme = value) } }
                Choice("Typeface", prefs.readerFont, listOf("Serif","Sans serif","Monospace")) { value -> model.preferences { it.copy(readerFont = value) } }
                ValueSlider("Size", prefs.readerSize.toFloat(), 14f..32f, 17, "${prefs.readerSize} sp") { value ->
                    model.preferences { it.copy(readerSize = value.toInt()) }
                }
            }
            SelectionContainer {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Foot(Address.display(page.address))
                    Heading(page.title, 28)
                    if (text == null) CircularProgressIndicator()
                    else Text(text.orEmpty().ifBlank { "No readable text was found on this page." },
                        fontFamily = when (prefs.readerFont) { "Serif" -> FontFamily.Serif; "Monospace" -> FontFamily.Monospace; else -> FontFamily.SansSerif },
                        fontSize = prefs.readerSize.sp, lineHeight = (prefs.readerSize * 1.55f).sp)
                }
            }
        }
    }
}

internal fun downloadName(suggested: String, collisionSuffix: String? = null): String {
    val basename = File(suggested).name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")
        .takeLast(150).trim(' ', '.').ifBlank { "download" }
    // Leave room for the app folder's UUID prefix or a duplicate's suffix.
    var name = basename
    while (name.toByteArray().size > 210) name = name.drop(1)
    name = name.trimStart(' ', '.').ifBlank { "download" }
    if (collisionSuffix == null) return name
    val extension = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    return name.take(extension) + "-" + collisionSuffix + name.drop(extension)
}

@Composable
fun DownloadPrompt(request: Overlay.DownloadRequest) {
    val model = browser
    val context = LocalContext.current
    val suggested = remember(request) { downloadName(request.filename) }
    val risky = suggested.substringAfterLast('.').lowercase() in setOf("apk","xapk","jar","sh","exe","dmg","bat","js","msi","zip","html") ||
        request.mime.equals("application/vnd.android.package-archive", ignoreCase = true)
    val ask = risky || model.prefs.confirmDownloads
    // Shared storage needs legacy write access on Android 9. Never publish a
    // file silently when the user has disabled download prompts.
    val canShare = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    var shared by remember(request, ask) { mutableStateOf(ask && canShare) }
    val publicName = remember(request) {
        if (model.profile.downloads.any { it.filename == suggested }) downloadName(suggested, newId().take(8))
        else suggested
    }
    val filename = if (shared) publicName else suggested
    fun download() {
        model.dismiss()
        if (model.privateMode || !Address.isWeb(request.url)) return
        runCatching {
            val manager = context.getSystemService(DownloadManager::class.java)
            val task = DownloadManager.Request(request.url.toUri()).setTitle(filename)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (shared) task.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            else task.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "${newId()}-$filename")
            request.mime?.let { task.setMimeType(it) }
            val number = manager.enqueue(task)
            val item = Download(number, request.url, filename)
            model.editSpace(model.space.profileId) { it.copy(downloads = listOf(item) + it.downloads) }
            model.tell(if (shared) "Saving to Downloads" else "Saving in Crest", "Show") {
                model.overlay = Overlay.Library(LibraryPage.Downloads)
            }
        }.onFailure { model.tell("Couldn’t start this download.") }
    }
    if (!ask) {
        LaunchedEffect(request) { download() }
        return
    }
    PaneAlert(model::dismiss, title = {
        Heading(if (risky) "Check this file before downloading" else "Download file?", 21)
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(filename, fontWeight = FontWeight.SemiBold)
            Text(Address.host(request.url))
            if (risky) Text("Only download files from sites you trust.", color = MaterialTheme.colorScheme.error)
            if (canShare) {
                Text("Save to", fontWeight = FontWeight.SemiBold)
                Segments(listOf(true, false), shared, { if (it) "Downloads" else "Crest only" }) { shared = it }
            }
            Text(if (shared) "Find this file in Files → Downloads."
                else "Saved in Crest. Uninstalling Crest removes this file.", fontSize = 13.sp)
        }
    }, confirmButton = { TextButton(::download) { Text("Download") } },
        dismissButton = { TextButton(model::dismiss) { Text("Cancel") } }, forPage = true)
}

fun Context.openDownload(item: Download, model: BrowserModel) {
    val manager = getSystemService(DownloadManager::class.java)
    val uri = manager.getUriForDownloadedFile(item.number)
    if (uri == null) { model.tell("This file hasn’t finished downloading or is unavailable."); return }
    runCatching {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, manager.getMimeTypeForDownloadedFile(item.number))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.onFailure { model.tell("No app can open this file.") }
}
