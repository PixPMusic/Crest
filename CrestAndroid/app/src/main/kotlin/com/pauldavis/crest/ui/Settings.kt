// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.pauldavis.crest.ui

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space

/** In the two-pane layout the destination is already named above the detail column. */
internal val LocalWideSettingsTitle = compositionLocalOf<String?> { null }

data class SettingPage(val panel: Panel, val label: String, val icon: ImageVector, val color: Color, val terms: String) {
    fun matches(query: String) = query.trim().split(' ').all { word -> (label + " " + terms).contains(word, true) }
}

val settingPages = listOf(
    SettingPage(Panel.General, "General", Icons.Rounded.Settings, Blue, "default browser startup sidebar translation language"),
    SettingPage(Panel.Tabs, "Tabs", Icons.Rounded.FilterNone, Sky, "close pinned saved tidy unload folder open links new moved"),
    SettingPage(Panel.Search, "Search", Icons.Rounded.Search, Butter, "engine Google DuckDuckGo suggestions results site providers palette calculator commands shortcut"),
    SettingPage(Panel.Appearance, "Appearance", Icons.Rounded.Palette, Coral, "address bar layout theme dark mode icons accent color dots animation toolbar window zoom"),
    SettingPage(Panel.Links, "Links", Icons.Rounded.Link, Sage, "Peek quick window routing routes external applications archive"),
    SettingPage(Panel.Spaces, "Spaces", Icons.Rounded.GridView, Blue, "order add delete sub-space appearance customize name search history cleanup archive"),
    SettingPage(Panel.Privacy, "Privacy & Permissions", Icons.Rounded.PanTool, Coral, "history archive download cookies tracking permission site website storage cache clear delete retention"),
    SettingPage(Panel.Blocking, "Ad Blocking", Icons.Rounded.Shield, Sage, "rules filters trackers hosts exceptions disabled sites"),
    SettingPage(Panel.Autofill, "Autofill", Icons.Rounded.Key, Butter, "passwords information forms credentials Android"),
    SettingPage(Panel.Advanced, "Advanced", Icons.Rounded.Tune, Sky, "setup onboarding getting started import export Javascript images downloads"),
    SettingPage(Panel.About, "About", Icons.Rounded.Info, Blue, "version licenses source copyright WebView Crest")
)

private fun Panel?.title() = when (this) {
    null -> ""
    Panel.SiteSearch -> "Search Providers"
    Panel.SpaceEditor -> "Space appearance"
    Panel.ClearData -> "Clear browsing data"
    Panel.Rules -> "Custom Filters"
    Panel.Routes -> "Link Routes"
    Panel.Licenses -> "Licenses"
    Panel.Details -> "More Customization"
    else -> settingPages.first { it.panel == this }.label
}

@Composable
fun SettingsSheet(initial: Panel?) {
    val model = browser
    var path by rememberSaveable(initial) { mutableStateOf(listOfNotNull(initial)) }
    var selectedId by rememberSaveable { mutableStateOf(model.space.id) }
    val selected = model.session.spaces.find { it.id == selectedId } ?: model.space
    val plan = LocalWindowPlan.current
    val wide = plan.wide
    val holder = rememberSaveableStateHolder()
    val speed = if (model.prefs.reduceMotion) 0 else 240
    val screen = path.lastOrNull() ?: if (wide) Panel.General else null
    var query by rememberSaveable { mutableStateOf("") }
    fun show(panel: Panel) {
        if (path.isEmpty() && wide) path = listOf(Panel.General, panel)
        else if (path.lastOrNull() != panel) path = path + panel
    }
    fun up() {
        if (path.isEmpty() || (wide && path.size <= 1)) model.dismiss()
        else path = path.dropLast(1)
    }
    @Composable
    fun index() {
        holder.SaveableStateProvider("root") {
            SettingsIndex(query, { query = it }, if (wide) path.firstOrNull() ?: Panel.General else null) {
                path = listOf(it)
            }
        }
    }
    @Composable
    fun detail(panel: Panel) {
        holder.SaveableStateProvider(panel.name) {
            Column(Modifier.fillMaxSize()
                .then(if (wide) Modifier.navigationBarsPadding().padding(bottom = 6.dp) else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(start = when {
                    !wide -> 16.dp
                    plan.crease?.vertical == true -> 9.dp
                    else -> 12.dp
                }, end = if (wide) 12.dp else 16.dp)
                .padding(top = when {
                    wide -> 0.dp
                    panel == Panel.General || panel == Panel.Privacy -> 32.dp
                    else -> 15.dp
                }, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 22.dp)) {
                if (model.privateMode) Foot("Changes here last until you leave Private Browsing.")
                when (panel) {
                    Panel.General -> GeneralSettings()
                    Panel.Tabs -> TabSettings()
                    Panel.Search -> SearchSettings(::show)
                    Panel.Appearance -> AppearanceSettings(::show)
                    Panel.Details -> DetailSettings()
                    Panel.Links -> LinkSettings(::show)
                    Panel.Routes -> Routes()
                    Panel.Spaces -> SpaceSettings(selected, { selectedId = it }, ::show)
                    Panel.SpaceEditor -> SpaceEditor(selected, customization = true)
                    Panel.SiteSearch -> Providers()
                    Panel.Privacy -> PrivacySettings(selected, { selectedId = it }, ::show)
                    Panel.ClearData -> ClearData(selected, ::up)
                    Panel.Blocking -> BlockingSettings(::show)
                    Panel.Rules -> FilterSettings()
                    Panel.Autofill -> AutofillSettings()
                    Panel.Advanced -> AdvancedSettings()
                    Panel.About -> AboutSettings(::show)
                    Panel.Licenses -> Licenses()
                }
            }
        }
    }
    if (wide) {
        WideSettingsSheet(plan, model::dismiss, navigation = { index() }) {
            BackHandler(path.size > 1) { up() }
            Column(Modifier.fillMaxSize()) {
                Header(screen.title(), model::dismiss, back = if (path.size > 1) ::up else null,
                    height = WindowPlan.SETTINGS_TITLE.dp)
                Crossfade(screen ?: Panel.General, animationSpec = tween(speed / 2), label = "Settings selection") {
                    CompositionLocalProvider(LocalWideSettingsTitle provides it.title()) { detail(it) }
                }
            }
        }
    } else {
        Sheet(model::dismiss) {
            BackHandler(path.isNotEmpty()) { up() }
            Column(Modifier.fillMaxWidth().fillMaxHeight(.934f).imePadding()) {
                Header(screen.title(), model::dismiss, back = if (screen != null) ::up else null)
                AnimatedContent(path, transitionSpec = {
                    val sign = if (targetState.size > initialState.size) 1 else -1
                    (slideInHorizontally(tween(speed)) { sign * it } + fadeIn(tween(speed))) togetherWith
                        (slideOutHorizontally(tween(speed)) { -sign * it / 3 } + fadeOut(tween(speed)))
                }, label = "Settings navigation") { stack ->
                    val panel = stack.lastOrNull()
                    if (panel == null) index() else detail(panel)
                }
            }
        }
    }
}

/** The native picker anchors its centered sheet at the bottom of the inner display. Keep
 * that frame independent of sidebar placement. Put the gutter at the reported physical fold. */
@Composable
private fun WideSettingsSheet(plan: WindowPlan, dismiss: () -> Unit,
                              navigation: @Composable () -> Unit, detail: @Composable () -> Unit) {
    val density = LocalDensity.current
    val system = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val x = maxOf(system.getLeft(density, LayoutDirection.Ltr), system.getRight(density, LayoutDirection.Ltr)) / density.density
    val y = system.getTop(density) / density.density
    val window = LocalWindowInfo.current.containerSize
    val frame = plan.settingsFrame(window.width / density.density, window.height / density.density, x, y)
    val tone = MaterialTheme.colorScheme.surfaceContainer
    val behindDark = browser.space.look.isDark
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(dismiss, modifier = Modifier.semantics { paneTitle = "Settings" },
        contentWindowInsets = { WindowInsets(0) },
        sheetState = state, sheetMaxWidth = frame.width.dp, containerColor = tone, contentColor = ink,
        scrimColor = Color.Black.copy(.68f), properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = !behindDark, isAppearanceLightNavigationBars = !dark),
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.height(WindowPlan.SETTINGS_HANDLE.dp).wrapContentSize(unbounded = true)) }) {
        val margin = frame.gutter.dp
        val body = Modifier.fillMaxWidth().sheetContentScroll(state).height((frame.height - WindowPlan.SETTINGS_HANDLE).coerceAtLeast(1f).dp)
        if (frame.stacked) {
            Column(body) {
                Box(Modifier.fillMaxWidth().height(frame.index.dp)) { navigation() }
                Spacer(Modifier.fillMaxWidth().height(margin))
                Box(Modifier.fillMaxWidth().weight(1f)) { detail() }
            }
        } else {
            Row(body) {
                Box(Modifier.fillMaxHeight().width(frame.index.dp)) { navigation() }
                if (frame.gutter > 1) Spacer(Modifier.fillMaxHeight().width(margin))
                else VerticalDivider(color = ink.copy(.13f))
                Box(Modifier.fillMaxHeight().weight(1f)) { detail() }
            }
        }
    }
}

@Composable
fun BuildInfo(open: (() -> Unit)? = null) {
    val version = remember { WebView.getCurrentWebViewPackage()?.versionName ?: "unavailable" }
    Group {
        Row(Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier)
            .padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mark(40.dp)
            Column {
                Text("Crest", style = display(17))
                Foot("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", size = 12)
                Foot("WebView $version", size = 12)
            }
        }
    }
}

@Composable
private fun SettingsIndex(query: String, changeQuery: (String) -> Unit, selected: Panel?, show: (Panel) -> Unit) {
    val entries = settingPages.filter { it.matches(query) }
    if (selected != null) {
        val focus = LocalFocusManager.current
        if (LocalWindowPlan.current.crease?.vertical == false) {
            val list = rememberLazyListState()
            LaunchedEffect(selected, entries) {
                val index = entries.indexOfFirst { it.panel == selected }
                if (index >= 0) list.scrollToItem((index - 1).coerceAtLeast(0))
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Settings", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    SearchField(query, "Search settings", Modifier.weight(1f), fill = formColor, change = changeQuery)
                }
                LazyRow(Modifier.fillMaxWidth().padding(top = 10.dp), state = list,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (entries.isEmpty()) item { Foot("No matching settings") }
                    items(entries, key = { it.panel.name }) { entry ->
                        FilterChip(selected = entry.panel == selected, onClick = { focus.clearFocus(); show(entry.panel) },
                            label = { Text(entry.label) }, leadingIcon = { Icon(entry.icon, null, Modifier.size(18.dp)) })
                    }
                }
            }
            return
        }
        val innerPadding = if (LocalWindowPlan.current.crease?.vertical == true) 9.dp else 14.dp
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = innerPadding)) {
            Box(Modifier.height(WindowPlan.SETTINGS_TITLE.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                Text("Settings", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            SearchField(query, "Search settings", fill = formColor, change = changeQuery)
            val selectedRow = remember { BringIntoViewRequester() }
            LaunchedEffect(selected, entries) {
                if (entries.any { it.panel == selected }) {
                    withFrameNanos { }
                    selectedRow.bringIntoView()
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().padding(bottom = 6.dp)
                .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                entries.forEach { item ->
                    NavigationDrawerItem(label = { Text(item.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(item.icon, null, Modifier.size(22.dp)) }, selected = selected == item.panel,
                        modifier = Modifier
                            .then(if (selected == item.panel) Modifier.bringIntoViewRequester(selectedRow) else Modifier)
                            .then(if (LocalDensity.current.fontScale <= 1.1f) Modifier.height(48.dp) else Modifier),
                        onClick = { focus.clearFocus(); show(item.panel) },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.onPrimary))
                }
                if (entries.isEmpty()) Foot("No matching settings", Modifier.padding(12.dp))
                if (query.isBlank()) {
                    Spacer(Modifier.height(12.dp))
                    BuildInfo { show(Panel.About) }
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Settings", Modifier.padding(bottom = 10.dp).semantics { heading() }, fontWeight = FontWeight.Bold,
                letterSpacing = (-.7).sp, fontSize = 34.sp, lineHeight = 40.sp)
            if (query.isBlank()) {
                BuildInfo { show(Panel.About) }
                Spacer(Modifier.height(34.dp))
            }
            Group {
                entries.forEachIndexed { index, item ->
                    if (index > 0) Line(64.dp)
                    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp)
                        .clickable(role = Role.Button) { show(item.panel) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(32.dp).background(item.color, RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(item.icon, null, Modifier.size(19.dp), tint = if (item.color == Blue) Color.White else Color(0xff101215))
                        }
                        Text(item.label, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = secondary.copy(.42f))
                    }
                }
            }
            if (entries.isEmpty()) {
                Heading("No results", 22, modifier = Modifier.padding(vertical = 12.dp))
                Foot("Search by a setting’s name or try a different word.")
            }
        }
        SearchField(query, "Search settings", Modifier.fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 14.dp).shadow(4.dp, CircleShape),
            fill = MaterialTheme.colorScheme.surfaceContainerHigh, change = changeQuery)
    }
}

@Composable
fun SpaceChoice(label: String, selected: Space, includeLast: Boolean = false, useLast: Boolean = false,
                onChoose: (String?) -> Unit) {
    val model = browser
    var open by remember { mutableStateOf(false) }
    Box {
        Option(label, trailing = {
            if (!useLast) SpaceMark(selected.look, 17.dp)
            Text(if (useLast) "Last used" else selected.label, Modifier.widthIn(max = 140.dp),
                fontSize = 16.sp, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(17.dp), tint = secondary)
        }) { open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(20.dp)) {
            if (includeLast) DropdownMenuItem(text = { Text("Last used") },
                onClick = { onChoose(null); open = false })
            model.session.orderedSpaces.forEach { space ->
                DropdownMenuItem(text = { Text(space.label) }, leadingIcon = { SpaceMark(space.look, 20.dp) },
                    trailingIcon = { if (space.id == selected.id && !useLast) Icon(Icons.Rounded.Check, null) },
                    onClick = { onChoose(space.id); open = false })
            }
        }
    }
}
