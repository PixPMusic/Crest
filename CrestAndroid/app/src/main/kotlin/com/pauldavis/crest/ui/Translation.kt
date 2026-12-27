// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import android.view.translation.*
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.google.gson.Gson
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.web.LivePage
import com.pauldavis.crest.web.LocalPages
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.*

/** Only pairs installed by the Android system are offered. No remote translation endpoint. */
@RequiresApi(31)
private fun available(context: Context): List<TranslationCapability> = runCatching {
    context.getSystemService(TranslationManager::class.java)
        .getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
        .filter { it.state == TranslationCapability.STATE_ON_DEVICE && it.targetSpec.locale.language == Locale.getDefault().language }
}.getOrDefault(emptyList())

@Composable
fun TranslationSettings() {
    val model = browser
    val context = LocalContext.current
    val p = model.prefs
    val supported by produceState(false) {
        if (Build.VERSION.SDK_INT >= 31) value = withContext(Dispatchers.IO) { available(context).isNotEmpty() }
    }
    Group("Translation", if (supported) "Uses Android’s installed languages to translate page text on this device."
        else "No on-device translation languages are available for this device’s language.") {
        Toggle("Offer to translate pages", p.offerTranslation) { v -> model.preferences { it.copy(offerTranslation = v) } }
        Line()
        Toggle("Translate automatically", p.autoTranslate, enabled = supported && p.offerTranslation) { v ->
            model.preferences { it.copy(autoTranslate = v) }
        }
    }
}

@Composable
fun TranslationOffer(page: LivePage) {
    val model = browser
    val context = LocalContext.current
    val lang = page.language
    LaunchedEffect(page, lang, model.prefs.offerTranslation, model.visiblePage) {
        if (Build.VERSION.SDK_INT < 31 || !model.prefs.offerTranslation || !model.visiblePage ||
            page.offered || lang.isBlank() || lang == Locale.getDefault().language || model.privateMode) return@LaunchedEffect
        val supported = withContext(Dispatchers.IO) { available(context).any { it.sourceSpec.locale.language == lang } }
        if (!supported || model.overlay != null || model.tab?.id != page.tabId) return@LaunchedEffect
        page.offered = true
        if (model.prefs.autoTranslate) model.overlay = Overlay.Translate
        else model.tell("This page is in ${Locale.forLanguageTag(lang).displayLanguage}.", "Translate") {
            if (model.tab?.id == page.tabId && model.visiblePage) model.overlay = Overlay.Translate
        }
    }
}

@Composable
fun TranslationSheet() {
    val model = browser
    val context = LocalContext.current
    val page = LocalPages.current.current ?: return
    var text by remember(page) { mutableStateOf<String?>(null) }
    LaunchedEffect(page) {
        if (Build.VERSION.SDK_INT < 31) { text = ""; return@LaunchedEffect }
        val pair = withContext(Dispatchers.IO) { available(context).find { it.sourceSpec.locale.language == page.language } }
        text = if (pair == null) "" else withTimeoutOrNull(15000L) {
            val original = suspendCancellableCoroutine<String> { continuation ->
                page.view.evaluateJavascript("(()=>{const e=document.querySelector('article,main,[role=main]')||document.body;return e?e.innerText.slice(0,24000):''})()") {
                    if (continuation.isActive) continuation.resume(runCatching { Gson().fromJson(it, String::class.java) }.getOrNull().orEmpty())
                }
            }
            if (original.isBlank()) "" else translate(context, pair, original)
        }.orEmpty()
    }
    Sheet(model::dismiss) {
        Header("Translate", model::dismiss)
        Column(Modifier.fillMaxWidth().fillMaxHeight(.76f).verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Heading(page.title, 24)
            when {
                text == null -> CircularProgressIndicator()
                text.isNullOrBlank() -> Foot("No on-device translation is available for this page and language.", size = 16)
                else -> {
                    Foot("Translated to ${androidx.compose.ui.platform.LocalConfiguration.current.locales[0].displayLanguage} on this device. Up to 24,000 characters.")
                    SelectionContainer { Text(text.orEmpty(), fontSize = 18.sp, lineHeight = 27.sp) }
                }
            }
        }
    }
}

@RequiresApi(31)
private suspend fun translate(context: Context, pair: TranslationCapability, source: String): String {
    val service = context.getSystemService(TranslationManager::class.java) ?: return ""
    val executor = context.mainExecutor
    val info = TranslationContext.Builder(pair.sourceSpec, pair.targetSpec).build()
    val translator = suspendCancellableCoroutine<Translator?> { continuation ->
        service.createOnDeviceTranslator(info, executor) { translator ->
            if (continuation.isActive) continuation.resume(translator) else translator?.destroy()
        }
    } ?: return ""
    return try {
        val chunks = source.chunked(1500)
        val request = TranslationRequest.Builder()
            .setTranslationRequestValues(chunks.map { TranslationRequestValue.forText(it) }).build()
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            translator.translate(request, signal, executor) { reply ->
                if (continuation.isActive && reply.isFinalResponse) {
                    val values = reply.translationResponseValues
                    continuation.resume(if (reply.translationStatus == TranslationResponse.TRANSLATION_STATUS_SUCCESS)
                        chunks.indices.joinToString("") { values[it]?.text?.toString() ?: chunks[it] } else "")
                }
            }
        }
    } finally { translator.destroy() }
}
