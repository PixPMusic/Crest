// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Space
import com.pauldavis.crest.web.SiteAccess

@Composable
internal fun SiteAccessPrompt(request: SiteAccess.Request, respond: (Boolean, Boolean) -> Unit) {
    var rememberDecision by remember { mutableStateOf(false) }
    val requested = request.resources.joinToString(" and ") { it.title.lowercase() }
    PaneAlert(cancel = { respond(false, false) }, title = { Heading("Allow access?", 22) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(request.site, style = MaterialTheme.typography.titleSmall)
            Text("This page wants to use your $requested.")
            Toggle("Remember for this site", rememberDecision) { rememberDecision = it }
            Foot("Your choice applies to this Space and its Sub-Spaces. Android may also ask for permission.")
        }
    }, confirmButton = {
        TextButton({ respond(true, rememberDecision) }) { Text(if (rememberDecision) "Allow" else "Allow once") }
    }, dismissButton = { TextButton({ respond(false, rememberDecision) }) { Text("Block") } }, forPage = true)
}

@Composable
internal fun OriginControls(profile: Space, origin: String) {
    val model = browser
    val settings = profile.permissions[origin].orEmpty()
    Capability.entries.forEachIndexed { index, item ->
        if (index != 0) Line()
        Choice(item.title, (settings[item] ?: SiteDecision.Ask).name, SiteDecision.entries.map { it.name }) { choice ->
            model.editSpace(profile.id) { SitePermissions.set(it, origin, setOf(item), SiteDecision.valueOf(choice)) }
        }
    }
    if (settings.isNotEmpty()) {
        Line()
        Option("Reset permissions", color = actionColor) {
            model.editSpace(profile.id) { it.copy(permissions = it.permissions - origin) }
        }
    }
}
