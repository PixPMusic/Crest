// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.R
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Tab
import com.pauldavis.crest.web.Completions
import com.pauldavis.crest.web.LocalPages
import kotlinx.coroutines.delay

@Composable
fun EngineLogo(engine: Engine, size: Dp = 20.dp) {
    val res = when (engine) {
        Engine.Google -> R.drawable.provider_google
        Engine.Bing -> R.drawable.provider_bing
        Engine.Brave -> R.drawable.provider_brave
        Engine.DuckDuckGo -> R.drawable.provider_duckduckgo
        Engine.Ecosia -> R.drawable.provider_ecosia
        else -> null
    }
    if (res == null) Icon(Icons.Rounded.Search, null, Modifier.size(size)) else
        Image(painterResource(res), null, Modifier.size(size))
}

private class Result(val title: String, val description: String = "", val hint: String = "",
                     val group: String = "", val icon: ImageVector = Icons.Outlined.Language,
                     val tab: Tab? = null, val engine: Engine? = null, val action: () -> Unit)

private fun suggestions(model: BrowserModel, text: String, editing: Boolean, remote: List<String>, provider: SiteSearch?,
                        commands: () -> List<BrowserCommand>, insert: (String) -> Unit): List<Result> {
    val prefs = model.prefs
    val query = text.trim()
    val url = Address.direct(query)
    val engine = model.space.engine ?: prefs.engine
    val results = mutableListOf<Result>()
    if (provider != null && query.isNotEmpty()) {
        return listOf(Result("Search " + provider.name, query, icon = Icons.Rounded.Search) {
            model.navigate(provider.search(query), editing)
        })
    }
    val tabs = model.session.orderedSpaces.sortedByDescending { it.id == model.space.id }.flatMap { space ->
        space.tabs.filter { it.kind != Kind.Start && it.id != (if (editing) model.tab?.id else null) }
            .map { space to it }
    }.distinctBy { it.second.id }.sortedByDescending { it.second.lastUsed }
    if (query.isEmpty()) {
        if (prefs.suggestTabs) tabs.take(5).forEach { (space, tab) ->
            results.add(Result(tab.label, if (space.id != model.space.id) space.label else "", "Switch to Tab",
                "Recent Tabs", tab = tab) { model.select(tab.id, space.id) })
        }
        return results
    }
    if (prefs.showCalculator) Calculator.result(query)?.let { value ->
        results += Result(value, query, "Use Result", icon = Icons.Rounded.Calculate) { insert(value) }
    }
    if (prefs.suggestTabs) tabs.filter { (_, t) ->
        t.label.contains(query, true) || t.url.contains(query, true)
    }.take(4).forEach { (space, tab) ->
        results += Result(tab.label, if (prefs.showReasons) "Already open in ${space.label}" else Address.display(tab.url),
            "Switch to Tab", "Tabs", tab = tab) { model.select(tab.id, space.id) }
    }
    val input = model.session.resolve(query) ?: return results
    val custom = prefs.provider(query) ?: prefs.custom?.takeIf { model.space.engine == null }
    val open = Result(if (url != null) Address.display(url) else "Search ${custom?.name ?: engine.label}",
        query, if (url != null) "Go" else "", icon = Icons.Outlined.Language, engine = if (url == null) engine else null) {
        model.navigate(input, editing)
    }
    if (results.isEmpty() || prefs.preferTabs || results.first().icon == Icons.Rounded.Calculate) results += open
    else results.add(0, open)
    remote.forEach { value ->
        results += Result(value, group = "Search", icon = Icons.Rounded.Search) {
            model.navigate(engine.template.replace("%s", java.net.URLEncoder.encode(value, "UTF-8")), editing)
        }
    }
    if (prefs.suggestHistory && !model.privateMode) {
        model.profile.history.filter { h ->
            (h.title.contains(query, true) || h.url.contains(query, true)) && tabs.none { it.second.url == h.url }
        }.take(5).forEach { h ->
            results += Result(h.title, h.url, if (prefs.showReasons) "Visited ${h.count}×" else "", "History", Icons.Rounded.History) {
                model.navigate(h.url, editing)
            }
        }
    }
    if (prefs.showCommands) {
        // Limit broad, single-character searches. Exact command names come first within
        // the Actions section. Typing an address always keeps navigation at the top.
        results += commands().asSequence()
            .filter { it.title.contains(query, true) && results.none { r -> r.title == it.title } }
            .sortedBy { if (it.title.equals(query, true)) 0 else if (it.title.startsWith(query, true)) 1 else 2 }
            .take(if (query.length == 1) 3 else 8)
            .map { Result(it.title, group = "Actions", icon = it.icon, action = it.run) }
            .toList()
        results += settingPages.filter { query.length >= 2 && it.matches(query) }.take(4).map { page ->
            Result(page.label, "Settings", group = "Actions", icon = page.icon) { model.overlay = Overlay.Settings(page.panel) }
        }
    }
    val order = prefs.resultOrder
    return results.sortedBy { item ->
        when {
            item.icon == Icons.Rounded.Calculate -> -3
            item === open && (url != null || !prefs.preferTabs) -> -2
            else -> order.indexOf(item.group.ifBlank { "Search" }).let { if (it < 0) order.size else it }
        }
    }
}

@Composable
fun CommandPalette(request: Overlay.Palette?) {
    val model = browser
    val editing = remember { request?.editing == true }
    val look = model.space.look
    val pool = LocalPages.current
    val current = remember { if (editing) model.tab?.let { pool.current?.displayedUrl(it) ?: it.url }.orEmpty() else "" }
    // An in-progress private address must never enter Android's saved-state bundle.
    var input by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    var provider by remember { mutableStateOf<SiteSearch?>(null) }
    val engine = model.space.engine ?: model.prefs.engine
    val searchText = input.text.trim()
    val eligible = provider == null && Completions.eligible(model.space, model.prefs, searchText)
    val remote by produceState<List<String>>(emptyList(), searchText, eligible, engine) {
        value = emptyList()
        if (eligible) {
            delay(300)
            value = Completions.fetch(engine, searchText)
        }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val results = suggestions(model, input.text, editing, remote, provider,
        commands = { browserCommands(context, model, pool) }) { input = TextFieldValue(it, TextRange(it.length)) }
    val scroll = rememberScrollState()
    LaunchedEffect(input.text) { scroll.scrollTo(0) }
    var selected by remember(input.text) { mutableIntStateOf(0) }
    val privateMode = model.privateMode
    val onDark = look.isDark
    fun submit() {
        val candidate = results.getOrNull(selected)
        if (candidate != null && input.text.isNotBlank()) {
            candidate.action()
        } else if (input.text.isNotBlank()) model.session.resolve(input.text)?.let { model.navigate(it, editing) }
    }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        delay(80)
        keyboard?.show()
    }
    Tone(onDark) {
        val bg = if (privateMode) Modifier.background(Color(0xff442455))
            else if (editing) Modifier.background(Color.Black.copy(.37f))
            else Modifier.wear(look).background(Color.Black.copy(if (onDark) .23f else .03f))
        Box(Modifier.fillMaxSize().then(bg)) {
            if (editing) Box(Modifier.fillMaxSize().clickable(onClick = model::dismiss))
            if (LocalPanes.current != null) Glyph(Icons.Rounded.Close, "Dismiss search", Modifier.align(Alignment.TopEnd)
                .padding(10.dp), click = model::dismiss)
            Column(Modifier.fillMaxWidth().statusBarsPadding().imePadding().verticalScroll(scroll)
                .padding(horizontal = 24.dp).padding(top = 36.dp, bottom = 90.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (!editing) {
                    Mark(48.dp, Modifier.shadow(5.dp, RoundedCornerShape(12.dp)))
                    Heading("Start Page", 30)
                    if (privateMode) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrivateGlasses(26.dp, ink)
                                Text("Private Browsing", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            }
                            Foot("Crest doesn’t save this session or use Autofill. Its separate site data is cleared when you exit.",
                                size = 15, align = TextAlign.Center)
                        }
                    }
                }
                ElevatedCard(Modifier.widthIn(max = 620.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge, elevation = CardDefaults.elevatedCardElevation(4.dp),
                    colors = CardDefaults.elevatedCardColors(contentColor = ink,
                        containerColor = when { privateMode -> Color(0xff392e3e); onDark -> Color(0xff282e36); else -> Paper })) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(start = 18.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (provider == null) Icon(Icons.Rounded.Search, "Choose keyboard", Modifier.size(28.dp).clip(CircleShape)
                            .clickable(role = Role.Button) {
                                focus.requestFocus()
                                context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                    .showInputMethodPicker()
                            }, tint = secondary)
                        else InputChip(selected = true, onClick = { provider = null }, label = {
                            Text(provider?.name.orEmpty(), maxLines = 1, modifier = Modifier.widthIn(max = 95.dp), overflow = TextOverflow.Ellipsis)
                        }, trailingIcon = { Icon(Icons.Rounded.Close, "Remove provider", Modifier.size(15.dp)) })
                        TextField(input, { input = it }, Modifier.weight(1f).focusRequester(focus)
                            .semantics { contentDescription = "Search or Enter URL" }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionDown -> selected = (selected + 1).coerceAtMost(results.lastIndex.coerceAtLeast(0))
                                    Key.DirectionUp -> selected = (selected - 1).coerceAtLeast(0)
                                    Key.Enter, Key.NumPadEnter -> submit()
                                    Key.Tab -> {
                                        val pick = if (model.prefs.tabProviders) model.prefs.provider(input.text, viaTab = true) else null
                                        if (pick == null) return@onPreviewKeyEvent false
                                        provider = pick
                                        input = TextFieldValue("")
                                    }
                                    Key.Backspace -> if (input.text.isEmpty() && provider != null) provider = null else return@onPreviewKeyEvent false
                                    Key.Escape -> model.dismiss()
                                    else -> return@onPreviewKeyEvent false
                                }
                                true
                            }, singleLine = true, textStyle = TextStyle(fontSize = 19.sp, color = ink),
                            colors = plainFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { submit() }),
                            placeholder = { Text("Search or Enter URL…", color = secondary, fontSize = 18.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis) })
                        if (editing) Glyph(Icons.Rounded.Cancel, "Clear", tint = secondary) { input = TextFieldValue("") }
                    }
                    if (results.isNotEmpty()) {
                        Line(0.dp)
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            results.forEachIndexed { i, item ->
                                if (!model.prefs.blended && item.group.isNotEmpty() && item.group != results.getOrNull(i-1)?.group) {
                                    Text(item.group, Modifier.padding(horizontal = 4.dp), color = secondary, fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp, lineHeight = 16.sp)
                                }
                                ResultRow(item, active = selected == i && (model.prefs.topHit || i > 0), follow = i > 0 && selected == i)
                            }
                        }
                    }
                }
            }
            if (!editing && LocalPanes.current == null) FilledTonalIconButton(onClick = model::showTabs,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)
                    .size(48.dp), colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = when { privateMode -> Color(0xffe5c5ec); onDark -> Color(0xffa3cce8); else -> Paper },
                    contentColor = Ink)) {
                Icon(Icons.Outlined.FilterNone, "Tabs", Modifier.size(21.dp))
            }
        }
    }
}

@Composable
private fun ResultRow(item: Result, active: Boolean, follow: Boolean) {
    val target = remember { BringIntoViewRequester() }
    LaunchedEffect(follow) { if (follow) target.bringIntoView() }
    val fg = if (active) Color(0xff151518) else ink
    CompositionLocalProvider(LocalContentColor provides fg) {
        Row(Modifier.fillMaxWidth().bringIntoViewRequester(target).heightIn(min = 54.dp).clip(RoundedCornerShape(13.dp))
            .background(if (active) Paper else Color.Transparent).clickable(onClick = item.action)
            .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(34.dp).background(fg.copy(.07f), RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                when {
                    item.tab != null -> TabMark(item.tab, 20.dp)
                    item.engine != null -> EngineLogo(item.engine)
                    else -> Icon(item.icon, null, Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp, lineHeight = 19.sp)
                if (item.description.isNotEmpty()) Text(item.description, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp, lineHeight = 15.sp, color = secondary)
            }
            if (item.hint.isNotBlank()) Text(item.hint, color = secondary, fontSize = 11.sp, maxLines = 1)
            if (active) Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, null, Modifier.size(17.dp), tint = secondary)
        }
    }
}
