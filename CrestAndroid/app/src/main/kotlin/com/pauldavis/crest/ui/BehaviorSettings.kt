// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import kotlin.math.roundToInt

@Composable
fun GeneralSettings() {
    val model = browser
    val prefs = model.prefs
    val target = model.session.spaces.find { it.id == prefs.startupSpace }
    DefaultBrowserGroup()
    Group("Startup") {
        Toggle("Start on new tab", !prefs.openLastPage) { enabled ->
            model.preferences { it.copy(openLastPage = !enabled) }
        }
        Line()
        SpaceChoice("Default Space", target ?: model.space, includeLast = true,
            useLast = target == null && model.session.spaces.size > 1) { id ->
            model.preferences { it.copy(startupSpace = id) }
        }
    }
    Group("Sidebar", "On wider screens, let the sidebar float over the page when you open it.") {
        Toggle("Allow floating sidebar", prefs.floatingSidebar) { value -> model.preferences { it.copy(floatingSidebar = value) } }
    }
    TranslationSettings()
}

@Composable
fun TabSettings() {
    val model = browser
    val p = model.prefs
    Group("New tabs") {
        Toggle("Switch to tabs opened from links", p.followNewTabs, "Applies when a link opens a new tab.") { enabled ->
            model.preferences { it.copy(followNewTabs = enabled) }
        }
        Line()
        Toggle("Follow tabs moved to another Space", p.followMoved) { enabled -> model.preferences { it.copy(followMoved = enabled) } }
        Line()
        Choice("Open new tabs at", if (p.newTabFirst) "Top" else "Bottom", listOf("Top", "Bottom")) { value ->
            model.preferences { it.copy(newTabFirst = value == "Top") }
        }
        Line()
        Toggle("Open new tabs in the current folder", p.sameFolder) { enabled -> model.preferences { it.copy(sameFolder = enabled) } }
    }
    Group("Pinned and saved tabs") {
        val policies = listOf("Resume last location", "Return to original URL")
        StackedChoice("Pinned tabs after closing", policies[if (p.resetPins) 1 else 0], policies) { value ->
            model.preferences { it.copy(resetPins = value == policies.last()) }
        }
        Line()
        StackedChoice("Saved tabs after closing", policies[if (p.resetSaved) 1 else 0], policies) { value ->
            model.preferences { it.copy(resetSaved = value == policies.last()) }
        }
        Line()
        Toggle("Keep saved tabs after unloading", p.keepSaved) { enabled -> model.preferences { it.copy(keepSaved = enabled) } }
    }
    Group("Tidy", "Groups open tabs from the same website into folders on this device.") {
        Toggle("Offer Tidy for open tabs", p.tidy) { enabled -> model.preferences { it.copy(tidy = enabled) } }
    }
}

@Composable
fun StackedChoice(label: String, value: String, values: List<String>, note: String? = null, choose: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 5.dp)) {
        Text(label, fontSize = 16.sp)
        if (note != null) Foot(note, size = 14)
        Box {
            TextButton({ visible = true }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(value, color = secondary, fontSize = 16.sp)
                Icon(Icons.Rounded.UnfoldMore, null, tint = secondary, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(visible, { visible = false }) {
                values.forEach { title ->
                    DropdownMenuItem({ Text(title) }, { choose(title); visible = false },
                        trailingIcon = { if (value == title) Icon(Icons.Rounded.Check, null, tint = activeColor) })
                }
            }
        }
    }
}

@Composable
fun LinkSettings(show: (Panel) -> Unit) {
    val model = browser
    val prefs = model.prefs
    Group("Links to other apps", "Private Browsing and automatic redirects ask before leaving Crest.") {
        Choice("Open links in apps", prefs.appLinks.name, AppLinks.entries.map { it.name }) { value ->
            model.preferences { it.copy(appLinks = AppLinks.valueOf(value)) }
        }
    }
    Group("Links from other apps") {
        Choice("Open in", if (prefs.externalPreview) "Quick Window" else "New Tab", listOf("Quick Window","New Tab")) { value ->
            model.preferences { it.copy(externalPreview = value == "Quick Window") }
        }
    }
    val times = mapOf(1 to "After 1 Hour", 6 to "After 6 Hours", 12 to "After 12 Hours", 24 to "After 24 Hours", 0 to "Never")
    Group("Quick Window") {
        Choice("Auto-archive", times[prefs.quickArchive] ?: "Never", times.values.toList()) { value ->
            model.preferences { it.copy(quickArchive = times.entries.first { row -> row.value == value }.key) }
        }
        Line()
        Toggle("Remember the chosen Space for each site", prefs.rememberRoute) { enabled ->
            model.preferences { it.copy(rememberRoute = enabled) }
        }
    }
    Group("Peek", "Touch and hold a link to open it in Peek. Keep Tab moves it into your Space.") {
        Toggle("Open cross-site links from pinned and saved tabs in Peek", prefs.peek) { enabled ->
            model.preferences { it.copy(peek = enabled) }
        }
        Line()
        Option("Open Peek with", value = "Touch and hold")
        Line()
        Option("Peek animation time", value = "${prefs.peekTime} ms")
        Slider(prefs.peekTime.toFloat(), { value ->
            model.preferences { it.copy(peekTime = (value / 10).roundToInt() * 10) }
        }, valueRange = 0f..750f, modifier = Modifier.padding(horizontal = 16.dp))
    }
    Group("Routing", "Links for matching sites open in the Space you choose.") {
        if (prefs.routes.isEmpty()) Option("No routes yet.", color = secondary)
        else prefs.routes.take(3).forEach { route ->
            Option(route.host, value = model.session.spaces.firstOrNull { it.id == route.spaceId }?.label,
                chevron = true) { show(Panel.Routes) }
        }
        Line()
        Option(if (prefs.routes.isEmpty()) "New Route" else "Edit Routes", Icons.Rounded.Add, color = actionColor) { show(Panel.Routes) }
    }
    Group("Sharing") {
        Toggle("Clean copied and shared links", prefs.clearTracking, "Remove common tracking parameters.") { value ->
            model.preferences { it.copy(clearTracking = value) }
        }
    }
}

@Composable
fun Routes() {
    val model = browser
    val spaces = model.session.orderedSpaces
    var text by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(model.space.id) }
    val host = Address.routeHost(text)
    Group("New Route", "Enter a domain such as example.com. Subdomains follow the same route.") {
        InlineField(text, "Website", keyboard = KeyboardType.Uri) { text = it }
        Line()
        SpaceChoice("Open in", spaces.firstOrNull { it.id == selected } ?: model.space) { selected = it ?: model.space.id }
        Line()
        Option("Save Route", Icons.Rounded.Add, color = actionColor, enabled = host != null) {
            if (host != null) model.preferences { prefs ->
                prefs.copy(routes = prefs.routes.filterNot { it.host == host } + Route(host, selected))
            }
            text = ""
        }
    }
    Group("Routing") {
        if (model.prefs.routes.isEmpty()) Option("No routes yet.", color = secondary)
        model.prefs.routes.forEachIndexed { index, route ->
            if (index > 0) Line()
            Option(route.host, detail = spaces.firstOrNull { it.id == route.spaceId }?.label, trailing = {
                Glyph(Icons.Outlined.Delete, "Remove " + route.host, tint = MaterialTheme.colorScheme.error) {
                    model.preferences { it.copy(routes = it.routes - route) }
                }
            }) { text = route.host; selected = route.spaceId }
        }
    }
}
