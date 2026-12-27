// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.Engine

@Composable
fun DefaultBrowserGroup() {
    val context = LocalContext.current
    fun held() = Build.VERSION.SDK_INT >= 29 &&
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
    var isDefault by remember { mutableStateOf(held()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isDefault = held() }
    val model = browser
    Group {
        if (LocalWindowPlan.current.wide) Option("Default browser",
            detail = if (isDefault) "Crest" else "Not default", trailing = {
                Glyph(Icons.Rounded.Refresh, "Check default browser", glyph = 20.dp, tint = activeColor) { isDefault = held() }
            })
        else Option("Default browser", trailing = {
            Icon(if (isDefault) Icons.Rounded.CheckCircleOutline else Icons.Rounded.Info, null,
                Modifier.size(19.dp), tint = if (isDefault) Sage else if (dark) Butter else actionColor)
            Text(if (isDefault) "Crest" else "Not default", color = if (!isDefault && dark) Butter else actionColor, fontSize = 15.sp)
            Glyph(Icons.Rounded.Refresh, "Check default browser", glyph = 18.dp, size = 30.dp, tint = activeColor) { isDefault = held() }
        })
        Line()
        Option("Open Settings…", color = actionColor) {
            val intent = if (Build.VERSION.SDK_INT >= 29 && !isDefault)
                context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_BROWSER)
            else Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            runCatching { launcher.launch(intent) }.onFailure { model.tell("Default app settings are unavailable.") }
        }
    }
}

@Composable
fun EngineChoice(title: String = "Search with") {
    val model = browser
    val prefs = model.prefs
    ProviderChoice(title, prefs.custom?.name ?: prefs.engine.label, custom = true) { label ->
        val engine = Engine.entries.find { it.label == label }
        model.preferences { it.copy(engine = engine ?: it.engine, activeCustomEngine = it.engines.find { e -> e.name == label }?.shortcut) }
    }
}

@Composable
fun BlockingGroup() {
    val model = browser
    val level = when {
        !model.prefs.blockAds -> "Off"
        model.prefs.strictBlocking -> "Strict"
        else -> "Balanced"
    }
    Group("Ad Blocking", when (level) {
        "Off" -> "Crest doesn’t block ads or trackers."
        "Strict" -> "Also blocks known analytics and social widgets. Some sites may break."
        else -> "Blocks ads and trackers while keeping sites working."
    }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Blocking", fontSize = 17.sp)
            Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 276.dp)) {
                Segments(listOf("Off","Balanced","Strict"), level, { it }) { choice ->
                    model.preferences { it.copy(blockAds = choice != "Off", strictBlocking = choice == "Strict") }
                }
            }
        }
    }
}
