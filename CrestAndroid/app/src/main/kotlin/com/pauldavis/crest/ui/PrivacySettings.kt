// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.web.LocalPages

@Composable
private fun Retention(label: String, days: Int, set: (Int) -> Unit) {
    val options = mapOf(0 to "Forever", 1 to "1 Day", 7 to "1 Week", 30 to "1 Month", 90 to "3 Months", 365 to "1 Year")
    Choice(label, options.getValue(days), options.values.toList()) { title ->
        set(options.entries.first { it.value == title }.key)
    }
}

@Composable
fun PrivacySettings(space: Space, select: (String) -> Unit, show: (Panel) -> Unit) {
    val model = browser
    val pool = LocalPages.current
    val context = LocalContext.current
    val profile = model.session.spaces.first { it.id == space.profileId }
    val prefs = model.prefs
    var search by remember(profile.id) { mutableStateOf("") }
    var sites by remember(profile.id) { mutableIntStateOf(30) }
    var removal by remember(profile.id) { mutableStateOf<String?>(null) }
    var retention by remember(space.id) { mutableStateOf<Pair<String, Int>?>(null) }
    val domains = profile.websites.filter { it.contains(search.trim(), true) }.sorted()
    Group {
        SpaceChoice("Space", space) { if (it != null) select(it) }
    }
    if (!model.privateMode) {
        Group("Keep", "Removing download records doesn’t delete the files.") {
            Retention("History", profile.historyDays) { retention = "History" to it }
            Line()
            Retention("Archived Tabs", space.archiveDays) { retention = "Archive" to it }
            Line()
            Retention("Download Records", profile.downloadsDays) { retention = "Downloads" to it }
        }
    }
    Group("Site permissions") {
        var open by remember(profile.id) { mutableStateOf<String?>(null) }
        if (profile.permissions.isEmpty()) Option(if (model.privateMode) "Blocked in Private Browsing" else "No saved permissions", color = secondary)
        profile.permissions.keys.sorted().forEachIndexed { index, site ->
            if (index > 0) Line()
            Option(site, if (site == open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) {
                open = if (site == open) null else site
            }
            if (site == open) OriginControls(profile, site)
        }
    }
    Group("Website data", "Sites visited in this profile may store data. Removing data can sign you out. Sub-Spaces share site data with their parent.") {
        SearchField(search, "Search Websites", Modifier.padding(12.dp), fill = ink.copy(.06f)) { search = it }
        if (domains.isEmpty()) Option(if (search.isBlank()) "No recorded sites" else "No results", color = secondary)
        domains.take(sites).forEach { host ->
            Line()
            Option(host, detail = "Website data", trailing = {
                TextButton({ removal = host }) { Text("Remove") }
            })
        }
        if (domains.size > sites) Option("Show More", color = actionColor) { sites += 30 }
        Line()
        Row(Modifier.fillMaxWidth().padding(end = 12.dp), horizontalArrangement = Arrangement.End) {
            TextButton({ removal = "" }) { Text("Remove All…", color = MaterialTheme.colorScheme.error) }
        }
    }
    Group("Clear browsing data") {
        Option("Choose data to clear", Icons.Outlined.DeleteSweep, chevron = true) { show(Panel.ClearData) }
    }
    Group("Privacy") {
        Toggle("Record browsing history", prefs.saveHistory, enabled = !model.privateMode) { value ->
            model.preferences { it.copy(saveHistory = value) }
        }
        Line()
        Toggle("Allow third-party cookies", prefs.thirdPartyCookies, enabled = !model.privateMode) { value ->
            model.preferences { it.copy(thirdPartyCookies = value) }
        }
        Line()
        Toggle("Clean copied links", prefs.clearTracking) { value -> model.preferences { it.copy(clearTracking = value) } }
        Line()
        Option("Android app permissions", Icons.AutoMirrored.Rounded.OpenInNew, color = actionColor) {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ("package:" + context.packageName).toUri())) }
                .onFailure { model.tell("App settings are unavailable.") }
        }
    }
    removal?.let { host ->
        val all = host.isEmpty()
        Confirm(if (all) "Remove all website data?" else "Remove data for $host?",
            "This may sign you out of " + (if (all) "sites in ${profile.label}." else "$host and its related sites."),
            "Remove", { removal = null }) {
            pool.clear(pool.profileName(profile), host.takeUnless { all }) {
                model.editSpace(profile.id) { it.copy(websites = if (all) emptySet() else it.websites - host) }
            }
            removal = null
        }
    }
    retention?.let { (kind, days) ->
        fun commit() {
            val id = if (kind == "Archive") space.id else profile.id
            model.editSpace(id) {
                when (kind) {
                    "Archive" -> it.copy(archiveDays = days)
                    "History" -> it.copy(historyDays = days)
                    else -> it.copy(downloadsDays = days)
                }.retain(now())
            }
            retention = null
        }
        if (days != 0) Confirm("Change retention?", "Records older than the selected period will be deleted from this device.",
            "Change", { retention = null }) { commit() }
        else LaunchedEffect(kind) { commit() }
    }
}

@Composable
fun ClearData(space: Space, done: () -> Unit) {
    val model = browser
    val pool = LocalPages.current
    val profile = model.session.spaces.first { it.id == space.profileId }
    val options = listOf("Browsing history", "Archived tabs", "Download records", "Cookies and site data", "Site permissions")
    var selected by remember { mutableStateOf(setOf(options.first())) }
    var confirm by remember { mutableStateOf(false) }
    Group(space.label, "Downloads on disk and your saved tabs will stay in place. History and site data are shared with Sub-Spaces.") {
        options.forEachIndexed { index, label ->
            if (index > 0) Line()
            Toggle(label, label in selected) { enabled -> selected = if (enabled) selected + label else selected - label }
        }
    }
    Group {
        Option("Clear Selected Data…", color = MaterialTheme.colorScheme.error, enabled = selected.isNotEmpty()) { confirm = true }
    }
    if (confirm) Confirm("Clear selected data?", "This cannot be undone.",
        "Clear", { confirm = false }) {
        model.editSpace(profile.id) { it.copy(history = if (options[0] in selected) emptyList() else it.history,
            websites = if (options[0] in selected) emptySet() else it.websites,
            downloads = if (options[2] in selected) emptyList() else it.downloads,
            permissions = if (options[4] in selected) emptyMap() else it.permissions) }
        if (options[1] in selected) model.editSpace(space.id) { it.copy(archive = emptyList()) }
        if (options[3] in selected) pool.clear(pool.profileName(profile), null) {
            model.editSpace(profile.id) { it.copy(websites = emptySet()) }
        }
        confirm = false
        done()
    }
}

@Composable
fun BlockingSettings(show: (Panel) -> Unit) {
    val p = browser.prefs
    val page = LocalPages.current.current
    BlockingGroup()
    Group("Ads and trackers", "A small built-in list blocks requests to selected advertising hosts. Strict adds analytics and social widgets. Reload open pages to apply changes.") {
        Option("Blocked on current page", value = (page?.blocked ?: 0).toString())
        Line()
        Option("Custom Filters", value = p.blockedHosts.size.toString(), chevron = true) { show(Panel.Rules) }
    }
    HostList(exceptions = true)
}

@Composable
fun FilterSettings() { HostList(exceptions = false) }

@Composable
private fun HostList(exceptions: Boolean) {
    val model = browser
    var input by remember { mutableStateOf("") }
    val host = Address.routeHost(input)
    val sites = if (exceptions) model.prefs.disabledSites else model.prefs.blockedHosts
    fun update(next: Set<String>) {
        model.preferences { if (exceptions) it.copy(disabledSites = next) else it.copy(blockedHosts = next) }
    }
    Group(if (exceptions) "Sites with blocking off" else "Block requests to",
        if (exceptions) "Blocking is off for pages on these hosts." else "Blocks resources from these domains and their subdomains on other websites.") {
        sites.sorted().forEach { site ->
            Option(site, trailing = {
                Glyph(Icons.Outlined.Delete, "Remove $site", tint = MaterialTheme.colorScheme.error) { update(sites - site) }
            })
            Line()
        }
        InlineField(input, "Website", keyboard = KeyboardType.Uri) { input = it }
        Line()
        Option("Add Website", Icons.Rounded.Add, color = actionColor, enabled = host != null && host !in sites) {
            if (host != null) update(sites + host)
            input = ""
        }
    }
}
