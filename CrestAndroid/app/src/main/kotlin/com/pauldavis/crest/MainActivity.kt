// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pauldavis.crest.model.Kind
import com.pauldavis.crest.ui.*
import com.pauldavis.crest.web.*

class MainActivity : ComponentActivity() {
    private val model by viewModels<BrowserModel>()
    private lateinit var pages: WebPool
    private var fileRequest: ValueCallback<Array<Uri>>? = null
    private val requestAccess = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (::pages.isInitialized) pages.access.onAndroidResult()
    }
    private fun completeFiles(files: Array<Uri>?) {
        val selected = files?.filter { it.scheme == "content" }?.takeIf { it.isNotEmpty() }
        fileRequest?.onReceiveValue(selected?.toTypedArray())
        fileRequest = null
    }
    private val choose = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        completeFiles(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }
    private val photo = registerForActivityResult(PickVisualMedia()) { uri -> completeFiles(uri?.let { arrayOf(it) }) }
    private val photos = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        completeFiles(uris.toTypedArray())
    }

    /** Ask the system for only the selected items. No broad photos or storage permission. */
    private fun chooseUpload(params: WebChromeClient.FileChooserParams) {
        val types = params.acceptTypes.flatMap { it.split(',') }.map { it.trim().lowercase() }.filter(String::isNotBlank).toSet()
        val media = when (types) {
            setOf("image/*") -> PickVisualMedia.ImageOnly
            setOf("video/*") -> PickVisualMedia.VideoOnly
            setOf("image/*", "video/*") -> PickVisualMedia.ImageAndVideo
            else -> types.singleOrNull()?.takeIf { it.matches(Regex("(image|video)/[a-z0-9.+-]+")) }
                ?.let { PickVisualMedia.SingleMimeType(it) }
        }
        when {
            media == null || params.isCaptureEnabled -> choose.launch(params.createIntent())
            params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE -> photos.launch(PickVisualMediaRequest(media))
            params.mode == WebChromeClient.FileChooserParams.MODE_OPEN -> photo.launch(PickVisualMediaRequest(media))
            else -> choose.launch(params.createIntent())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pages = WebPool(this, model, requestAccess::launch) { reply, params ->
            fileRequest?.onReceiveValue(null)
            fileRequest = reply
            runCatching { chooseUpload(params) }.onFailure {
                fileRequest = null
                model.tell("No file picker found.")
            }.isSuccess
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    model.maintainWorkspace()
                    delay(60_000)
                }
            }
        }
        if (savedInstanceState == null) handle(intent)
        setContent {
            BrowserTheme(model) {
                CompositionLocalProvider(LocalPages provides pages, LocalFavicons provides pages.favicons) {
                    ObserveWindow {
                    val colorsDark = when {
                        !model.ready || model.setup -> true
                        LocalWindowPlan.current.wide -> model.space.look.isDark
                        model.overlay is Overlay.Palette && !(model.overlay as Overlay.Palette).editing -> model.space.look.isDark
                        model.visiblePage -> dark
                        else -> model.space.look.isDark
                    }
                    SideEffect {
                        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!model.privateMode)
                        else if (model.privateMode) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.isAppearanceLightStatusBars = !colorsDark
                        controller.isAppearanceLightNavigationBars = !colorsDark
                    }
                    BrowserContent(model, pages)
                    }
                }
            }
        }
    }

    override fun onKeyShortcut(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (::pages.isInitialized && runShortcut(this, model, pages, event)) return true
        return super.onKeyShortcut(keyCode, event)
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>,
                                            menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        if (::pages.isInitialized) shortcutGroup(this, model, pages)?.let(data::add)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.takeIf { com.pauldavis.crest.model.Address.isWeb(it) }?.let(model::external)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.take(8192)?.let(model::external)
        }
    }

    override fun onUserInteraction() { super.onUserInteraction(); model.lastInteraction = System.currentTimeMillis() }
    override fun onResume() { super.onResume(); pages.resume() }
    override fun onPause() { pages.pause(); super.onPause() }
    override fun onDestroy() {
        fileRequest?.onReceiveValue(null)
        fileRequest = null
        pages.destroy()
        super.onDestroy()
    }
}

@Composable
private fun BrowserContent(model: BrowserModel, pages: WebPool) {
    val snackbar = remember { SnackbarHostState() }
    val note = model.notice
    LaunchedEffect(note) {
        if (note != null) {
            val chosen = snackbar.showSnackbar(note.message, note.action,
                duration = if (note.action == null) SnackbarDuration.Short else SnackbarDuration.Long)
            if (chosen == SnackbarResult.ActionPerformed) note.run?.invoke()
            if (model.notice == note) model.notice = null
        }
    }
    if (!model.ready) {
        Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) { Mark(72.dp) }
        return
    }
    LaunchedEffect(model.recovery) { if (!model.recovery) pages.sweepOrphans(model.allSpaces) }
    LaunchedEffect(model.allSpaces) {
        pages.prune(model.allSpaces)
        model.pruneSettings()
    }
    Box(Modifier.fillMaxSize().background(Ink)) {
        if (model.recovery) {
            AlertDialog(onDismissRequest = {}, title = { Heading("Couldn’t open your session", 22) },
                text = { Text("Keep a recovery copy on this device and start with a new Space.") },
                confirmButton = { TextButton(model::recover) { Text("Keep copy and start over") } })
        } else {
            val speed = if (model.prefs.reduceMotion) 0 else 320
            if (!model.setup || model.session.onboarded) {
                BrowserWindow(model, pages)
            }
            AnimatedVisibility(model.setup, exit = slideOutVertically(tween(speed)) { it },
                enter = slideInVertically(tween(speed)) { it }) { Onboarding() }
        }
        pages.access.prompt?.let { request ->
            key(request) { SiteAccessPrompt(request, pages.access::respond) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
            .padding(horizontal = 12.dp, vertical = 76.dp))
    }
}

@Composable
private fun BrowserWindow(model: BrowserModel, pages: WebPool) {
    val overlay = model.overlay
    val active = pages.current
    val wide = LocalWindowPlan.current.wide
    val settings = model.visibleTab?.takeIf { it.kind == Kind.Settings }
    LaunchedEffect(wide, overlay, settings?.id) { model.adaptSettings(wide) }
    val speed = if (model.prefs.reduceMotion) 0 else 245
    BackHandler(enabled = !model.setup && (model.visiblePage || model.privateMode || overlay != null)) {
        when {
            overlay != null -> model.dismiss()
            settings != null -> {
                val navigation = model.settingsFor(settings.id)
                if (navigation.path.size > 1) navigation.path = navigation.path.dropLast(1)
                else model.close(settings.id)
            }
            model.finding -> { model.finding = false; active?.view?.clearMatches() }
            model.visiblePage && active?.canBack == true -> active.view.goBack()
            model.visiblePage -> model.showTabs()
            model.privateMode -> model.switchPrivacy()
        }
    }
    key(model.privateMode) {
        val saved = if (model.privateMode) null else LocalSaveableStateRegistry.current
        CompositionLocalProvider(LocalSaveableStateRegistry provides saved) {
            PrivateInput(model.privateMode) {
                Box(Modifier.fillMaxSize()) {
                    AdaptiveWorkspace(speed)
                    if (overlay != null && overlay !is Overlay.Palette) BrowserOverlays(overlay)
                }
            }
        }
    }
}
