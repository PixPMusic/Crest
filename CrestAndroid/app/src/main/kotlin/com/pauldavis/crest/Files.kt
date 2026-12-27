// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pauldavis.crest.model.*
import com.pauldavis.crest.ui.Heading
import com.pauldavis.crest.ui.PaneAlert
import com.pauldavis.crest.ui.SpaceMark
import com.pauldavis.crest.ui.browser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android's document picker owns access. No storage permission or background exchange. */
@Composable
fun rememberImport(example: Boolean = false): () -> Unit {
    val model = browser
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var incoming by remember { mutableStateOf<Session?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    fun review(uri: Uri?) {
        if (model.privateMode || reading || (uri == null && !example)) return
        reading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val input = if (example) context.assets.open("example-spaces.json")
                        else requireNotNull(context.contentResolver.openInputStream(requireNotNull(uri)))
                    input.use { WorkspaceDocument.read(it).asSession() }
                }
            }
            reading = false
            if (!model.privateMode) {
                incoming = result.getOrNull()
                failed = result.isFailure
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::review)
    if (failed) {
        val close = { failed = false }
        PaneAlert(close, title = { Heading("Couldn’t import Spaces", 22) },
            text = { Text("Choose a compatible Crest Browser Data or Crest Spaces JSON file up to 4 MB. Your existing Spaces are unchanged.") },
            confirmButton = { TextButton(close) { Text("OK") } }, dismissButton = {})
    }
    incoming?.let { doc ->
        ReviewSpaces(doc, example) { incoming = null }
    }
    return {
        if (example) review(null)
        else runCatching { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            .onFailure { failed = true }
    }
}

@Composable
fun rememberExport(): () -> Unit {
    val model = browser
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null || model.privateMode) return@rememberLauncherForActivityResult
        val current = model.session
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = WorkspaceDocument.snapshot(current).json()
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(json) }
                }
            }
            model.tell(if (result.isSuccess) "Spaces exported" else "Couldn’t export Spaces")
        }
    }
    return { save.launch("Crest-Spaces.json") }
}

@Composable
internal fun ReviewSpaces(doc: Session, example: Boolean = false, cancel: () -> Unit) {
    val model = browser
    val fits = model.session.spaces.size + doc.spaces.size <= MAX_SPACES
    PaneAlert(cancel, title = { Heading(if (example) "Try an example Space?" else "Add Spaces?", 22) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(if (example) "Add Research and open W3C and Example Domain in Split View. This will connect to both websites."
                else "Add new copies on this device. Your current Spaces will stay in place.")
            if (!fits) Text("Adding these Spaces would exceed the limit of $MAX_SPACES.", color = MaterialTheme.colorScheme.error)
            doc.orderedSpaces.forEach { space ->
                Row(Modifier.fillMaxWidth().padding(start = if (space.parentId == null) 0.dp else 18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SpaceMark(space.look, 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text(space.label, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        val tabs = space.webIds.size
                        val folders = space.folders.size
                        Text("$tabs web " + (if (tabs == 1) "tab" else "tabs") + "  ·  $folders " +
                            (if (folders == 1) "folder" else "folders"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(if (example) "You can remove Research later in Settings → Spaces."
                else "History, archived pages, credentials and site data are excluded.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({
        if (!model.privateMode) {
            val copies = doc.importCopies()
            model.update { it.copy(spaces = it.spaces + copies) }
            if (example) {
                val first = copies.first()
                first.selectedId?.let { model.select(it, first.id) } ?: model.showSpace(first.id)
            } else {
                if (model.overlay is Overlay.Settings) model.dismiss()
                val count = copies.size
                model.tell(if (count == 1) "Space added" else "$count Spaces added")
            }
        }
        cancel()
    }, enabled = fits) { Text(if (example) "Add and open" else "Add") } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}
