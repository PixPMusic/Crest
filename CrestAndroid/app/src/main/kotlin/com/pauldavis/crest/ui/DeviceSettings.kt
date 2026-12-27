// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.pauldavis.crest.*
import com.pauldavis.crest.web.LocalPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Transfer() {
    val model = browser
    val save = rememberExport()
    if (model.privateMode) {
        Group { Option("Exit Private Browsing to import or export Spaces.", color = secondary) }
        return
    }
    val open = rememberImport()
    Group("Import and export", "Import a Crest Browser Data or Crest Spaces JSON file up to 4 MB. Crest exports unencrypted web tab URLs, titles, themes and folders. History, cookies, passwords and private sessions stay out.") {
        Option("Import Spaces…", Icons.Rounded.FileOpen, color = actionColor, click = open)
        Line()
        Option("Export Spaces…", Icons.Rounded.SaveAlt, color = actionColor, click = save)
    }
}

@Composable
fun AutofillSettings() {
    val model = browser
    val context = LocalContext.current
    val service = context.getSystemService(AutofillManager::class.java)
    Group("Autofill", "Android manages saved credentials and addresses. Crest doesn’t store passwords. Private Browsing turns off form filling.") {
        Toggle("Use Android Autofill", model.prefs.autofill && !model.privateMode, enabled = !model.privateMode) { value ->
            model.preferences { it.copy(autofill = value) }
        }
        Line()
        Option("Autofill service", value = if (service?.isEnabled == true) "Available" else "Off")
        Line()
        Option("Open Android Settings…", Icons.AutoMirrored.Rounded.OpenInNew, color = actionColor) {
            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                ("package:" + context.packageName).toUri())) }.recoverCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            }.onFailure { model.tell("Autofill settings are unavailable.") }
        }
    }
}

@Composable
fun AdvancedSettings() {
    val model = browser
    val p = model.prefs
    val example = rememberImport(example = true)
    Group("Setup") {
        Option("Getting Started", Icons.Outlined.AutoStories) { model.openGuide() }
        Line()
        Option("Try an Example Space", Icons.Outlined.ViewWeek, enabled = !model.privateMode, click = example)
        Line()
        Option("Run Setup Again", Icons.Outlined.Tune, enabled = !model.privateMode) {
            model.resetChrome()
            model.setup = true
        }
    }
    Transfer()
    Group("Webpages", "Reader and translation need JavaScript to get visible text from a page.") {
        Toggle("JavaScript", p.javaScript) { value -> model.preferences { it.copy(javaScript = value) } }
        Line()
        Toggle("Load images", p.images) { value -> model.preferences { it.copy(images = value) } }
    }
    Group("Downloads", "Automatic downloads stay in Crest. Crest always asks before downloading potentially unsafe files.") {
        Toggle("Ask before downloading", p.confirmDownloads, enabled = !model.privateMode) { value ->
            model.preferences { it.copy(confirmDownloads = value) }
        }
    }
}

@Composable
fun AboutSettings(show: (Panel) -> Unit) {
    val model = browser
    BuildInfo()
    Group("About Crest", "Experimental Android build using CrestCore and Android System WebView.") {
        Option("CrestMobile", detail = "© 2026 Paul Davis • MPL 2.0", value = "3e91092")
        Line()
        Option("Upstream source", Icons.AutoMirrored.Rounded.OpenInNew, color = actionColor) {
            model.navigate("https://github.com/crest-browser/Crest/tree/3e910926e3612946bde1beed927da0a6dc9e6d96")
        }
        Line()
        Option("Licenses and credits", Icons.Outlined.Description, chevron = true) { show(Panel.Licenses) }
    }
}

@Composable
fun Licenses() {
    val context = LocalContext.current
    val documents = listOf("NOTICE", "LICENSE", "THIRD_PARTY_NOTICES.md", "TRADEMARKS.md",
        "DotNet-LICENSE.txt", "AlloVariable-OFL.txt", "HeraldicArtworkCredits.txt", "Apache-2.0.txt")
    var current by remember { mutableStateOf(documents.first()) }
    val text by produceState("", current) {
        value = withContext(Dispatchers.IO) { context.assets.open(current).bufferedReader().use { it.readText() } }
    }
    Group {
        Choice("Document", current, documents) { current = it }
    }
    SelectionContainer { Text(text, fontSize = 14.sp, lineHeight = 20.sp) }
}
