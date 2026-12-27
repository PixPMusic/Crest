// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/** An advisory request to the active IME. The keyboard remains an independent app.
 * Apply after the editor configures its connection so existing action and layout flags survive. */
internal fun EditorInfo.requestPrivateInput() {
    imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
}

internal class PrivateWebView(context: Context) : WebView(context) {
    init {
        isSaveEnabled = false
        isSaveFromParentEnabled = false
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs).also { outAttrs.requestPrivateInput() }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PrivateInput(privateMode: Boolean, content: @Composable () -> Unit) {
    if (!privateMode) { content(); return }
    val interceptor = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(PlatformTextInputMethodRequest { info ->
                request.createInputConnection(info).also { info.requestPrivateInput() }
            })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
