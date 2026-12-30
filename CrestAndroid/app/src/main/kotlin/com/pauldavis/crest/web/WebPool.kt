// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:Suppress("RequiresFeature", "SetJavaScriptEnabled")

package com.pauldavis.crest.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Message
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.core.graphics.createBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import com.pauldavis.crest.BrowserModel
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.PrivateWebView
import com.pauldavis.crest.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

val LocalPages = staticCompositionLocalOf<WebPool> { error("Missing WebView owner") }

data class PageError(val address: String, val message: String)

class LivePage(val view: WebView, spaceId: String, val tabId: String, val profile: String,
               val isolated: Boolean, val dark: Boolean, transient: Boolean, val popup: Boolean = false) {
    var spaceId by mutableStateOf(spaceId)
        internal set
    var transient = transient
        private set

    fun promote() { transient = false }

    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(true)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var error by mutableStateOf<PageError?>(null)
    var title by mutableStateOf("")
    var address by mutableStateOf("")
    var language by mutableStateOf("")
    var offered = false
    var matches by mutableIntStateOf(0)
    var matchIndex by mutableIntStateOf(0)
    var blocked by mutableIntStateOf(0)
    var preview by mutableStateOf<ImageBitmap?>(null)
    val blockedCount = AtomicInteger()
    @Volatile var filter = Filter()
    @Volatile var topHost = ""
    var destroyed by mutableStateOf(false)
    var lastUse = now()
    val defaultUserAgent: String = view.settings.userAgentString

    fun displayedUrl(tab: Tab) = address.takeIf(Address::isWeb) ?: tab.url

    fun history() {
        canBack = view.canGoBack()
        canForward = view.canGoForward()
    }

    /** Only an in-memory card preview for a normal tab, never written to the session. */
    fun thumbnail() {
        if (isolated || transient || destroyed || view.width <= 0 || view.height <= 0 || error != null) return
        val width = 480
        val scale = width.toFloat() / view.width
        val bitmap = createBitmap(width, (view.height * scale).toInt().coerceIn(1, 800))
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
        view.draw(canvas)
        preview = bitmap.asImageBitmap()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        detach()
        view.stopLoading()
        view.webChromeClient = null
        view.webViewClient = WebViewClient()
        view.destroy()
    }
    fun detach() {
        (view.parent as? ViewGroup)?.removeView(view)
        view.onPause()
    }
}

data class Filter(
    val enabled: Boolean = false, val strict: Boolean = false,
    val disabledSites: Set<String> = emptySet(), val blockedHosts: Set<String> = emptySet()
) {
    fun blocks(top: String, request: String): Boolean {
        if (!enabled || top in disabledSites || request.isEmpty() || top == request) return false
        fun matches(host: String) = request == host || request.endsWith(".$host")
        return basic.any(::matches) || blockedHosts.any(::matches) || (strict && extra.any(::matches))
    }
    companion object {
        private val basic = setOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com",
            "adservice.google.com", "adsystem.com", "amazon-adsystem.com", "scorecardresearch.com",
            "adroll.com", "taboola.com", "outbrain.com", "criteo.com", "criteo.net", "adsrvr.org", "rubiconproject.com")
        private val extra = setOf("google-analytics.com", "googletagmanager.com", "connect.facebook.net",
            "analytics.twitter.com", "hotjar.com", "mixpanel.com", "segment.io", "segment.com", "clarity.ms")
    }
}

/** Activity-scoped WebViews. Sub-Spaces use their primary Space's profile. A private visit never
 * falls back to the default profile, even on WebView builds without multi-profile support. */
class WebPool(
    private val activity: Activity,
    private val model: BrowserModel,
    requestPermissions: (Array<String>) -> Unit,
    private val chooseFiles: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean
) {
    val access = SiteAccess(activity, model, requestPermissions)
    val favicons = mutableStateMapOf<String, ImageBitmap>()
    private val pages = mutableStateMapOf<String, LivePage>()
    private val profiles by lazy { WebProfiles.supported }
    private val knownProfiles = mutableSetOf<String>()
    private var swept = false
    val supportsIsolation get() = profiles
    val current get() = model.tab?.let { pages[it.id] }
    fun get(id: String) = pages[id]

    fun profileName(space: Space): String = WebProfiles.name(space)

    fun prune(spaces: List<Space>) {
        val alive = spaces.associateBy { it.id }
        pages.values.toList().forEach { page ->
            val owner = alive[page.spaceId]
            val item = owner?.tab(page.tabId)
            if (owner == null || profileName(owner) != page.profile ||
                (!page.transient && (item == null || item.asleep || item.kind != Kind.Web))) {
                release(page.tabId)
            }
        }
        val keep = spaces.mapTo(hashSetOf(), ::profileName)
        val obsolete = knownProfiles - keep
        if (obsolete.isNotEmpty() && profiles) obsolete.forEach(::discardProfile)
    }

    fun sweepOrphans(spaces: List<Space>) {
        if (swept || !profiles) return
        swept = true
        val keep = spaces.mapTo(hashSetOf(), ::profileName)
        ProfileStore.getInstance().allProfileNames.filter {
            (it.startsWith("temporary-") || it.startsWith("space-")) && it !in keep
        }.forEach(::discardProfile)
    }

    private fun discardProfile(name: String) {
        knownProfiles.remove(name)
        WebProfiles.discard(name)
    }

    fun clear(name: String, host: String?, complete: () -> Unit = {}) {
        if (!WebProfiles.clear(name, host, clearLegacyCache = {
                pages.values.firstOrNull { it.profile == name }?.view?.clearCache(true)
            }, complete = complete)) model.tell("This WebView can only clear all site data.")
    }

    fun release(id: String) {
        pages.remove(id)?.let { access.cancel(it); it.destroy() }
        favicons.remove(id)
    }
    fun pause() { pages.values.forEach { it.view.onPause() } }
    fun resume() { pages.values.filter { it.view.parent != null }.forEach { it.view.onResume() } }
    fun destroy() {
        pages.values.toList().forEach { release(it.tabId) }
        if (!activity.isChangingConfigurations) knownProfiles.filter { it.startsWith("temporary-") }.forEach(::discardProfile)
    }

    fun acquire(space: Space, tab: Tab, dark: Boolean, transient: Boolean = false, popup: Boolean = false): LivePage {
        val name = profileName(space)
        check(profiles)
        pages[tab.id]?.let {
            val shared = it.spaceId != space.id && !it.transient && !transient &&
                tab.placement == Placement.Pinned && it.profile == name &&
                model.session.viewedSpace(it.spaceId)?.tab(tab.id)?.placement == Placement.Pinned
            if ((it.spaceId == space.id || shared) && it.profile == name &&
                (it.dark == dark || it.popup && it.transient) && !it.destroyed) {
                if (shared) {
                    access.cancel(it)
                    it.spaceId = space.id
                }
                it.lastUse = now()
                return it
            }
            release(tab.id)
        }
        // Retain requested pages ahead of ordinary background tabs, even when the
        // oldest page is pinned. Keep a hard cap when every page asks to stay loaded.
        if (pages.size >= 9) {
            val preserve = model.allSpaces.flatMap { it.tabs }.filter { it.keepLoaded }.mapTo(hashSetOf()) { it.id }
            pages.values.asSequence().filter { it.view.parent == null }
                .minWithOrNull(compareBy<LivePage> { it.tabId in preserve }.thenBy { it.lastUse })
                ?.let { release(it.tabId) }
        }
        val theme = if (dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar
        val context = ContextThemeWrapper(activity, theme)
        val view = if (space.privateMode) PrivateWebView(context) else WebView(context)
        WebProfiles.attach(view, space)
        if (profiles) knownProfiles += name
        val page = LivePage(view, space.id, tab.id, name, space.privateMode, dark, transient, popup)
        pages[tab.id] = page
        configure(page, space, tab, model.prefs)
        attachClients(page)
        if (!popup && Address.isWeb(tab.url)) view.loadUrl(tab.url)
        return page
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(page: LivePage, space: Space, tab: Tab, prefs: Preferences) {
        val view = page.view
        page.filter = Filter(space.blockAds ?: prefs.blockAds, prefs.strictBlocking, prefs.disabledSites, prefs.blockedHosts)
        view.settings.apply {
            javaScriptEnabled = prefs.javaScript
            domStorageEnabled = true
            setGeolocationEnabled(!space.privateMode && !page.transient)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = tab.desktop
            cacheMode = if (space.privateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            textZoom = tab.zoom ?: prefs.textZoom
            loadsImagesAutomatically = prefs.images
            val agent = if (tab.desktop) page.defaultUserAgent.replace("Mobile", "")
                .replace(Regex("\\(Linux; Android [^)]*\\)"), "(X11; Linux x86_64)") else page.defaultUserAgent
            if (userAgentString != agent) userAgentString = agent
        }
        view.importantForAutofill = if (prefs.autofill && !space.privateMode) View.IMPORTANT_FOR_AUTOFILL_AUTO
            else View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        val cookies = WebViewCompat.getProfile(view).cookieManager
        cookies.setAcceptThirdPartyCookies(view, prefs.thirdPartyCookies && !space.privateMode)
    }

    private fun canOpenApp(page: LivePage): Boolean {
        if (page.destroyed || !page.view.isShown || model.setup || model.recovery || access.prompt != null ||
            page.spaceId != model.space.id || page.profile != profileName(model.space)) return false
        val overlay = model.overlay
        return if (page.transient) {
            overlay is Overlay.Peek && overlay.tab.id == page.tabId && overlay.prompt == null
        } else {
            overlay == null && model.visibleTab?.id == page.tabId
        }
    }

    private fun launch(link: AppLink): Boolean {
        val intent = link.intent(model.prefs.clearTracking) ?: return false
        return try {
            activity.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) { false }
        catch (_: SecurityException) { false }
    }

    private fun stayInBrowser(page: LivePage, link: AppLink) {
        val url = link.fallback
        if (url == null) {
            model.tell("No app is available for this link.")
        } else if (url != page.view.url) {
            // WebView.loadUrl bypasses shouldOverrideUrlLoading for this first request.
            page.view.post {
                if (canOpenApp(page) && pages[page.tabId] === page) page.view.loadUrl(url)
            }
        }
    }

    fun respondToAppLink(request: Overlay.OpenApp, open: Boolean) {
        val overlay = model.overlay
        if (((overlay as? Overlay.Peek)?.prompt ?: overlay) !== request) return
        model.dismiss()
        val page = pages[request.source] ?: return
        if (!canOpenApp(page)) return
        if (open && model.prefs.appLinks != AppLinks.Never && launch(request.link)) return
        if (open || request.link.fallback != null) stayInBrowser(page, request.link)
    }

    private fun handleAppLink(page: LivePage, request: WebResourceRequest, web: Boolean): Boolean {
        if (!canOpenApp(page)) return !web
        val gesture = request.hasGesture() && !request.isRedirect
        val decision = model.prefs.appLinks.decision(page.isolated, gesture)
        if (web && (!gesture || decision == AppLinks.Never || request.url.scheme != "https")) return false
        val candidate = AppLink.from(request.url)
        if (candidate == null) {
            if (!web) model.tell("This link can’t be opened in the browser.")
            return !web
        }
        if (decision == AppLinks.Never) {
            if (candidate.fallback != null) stayInBrowser(page, candidate)
            else model.tell("Opening links in apps is turned off.")
            return true
        }
        val link = candidate.resolve(activity)
        if (link == null) {
            if (!web) stayInBrowser(page, candidate)
            return !web
        }
        if (decision == AppLinks.Always && page.view.hasWindowFocus()) {
            if (launch(link)) return true
            if (!web) stayInBrowser(page, link)
            return !web
        }
        model.showPagePrompt(Overlay.OpenApp(link, page.tabId), page.tabId)
        return true
    }

    private fun attachClients(page: LivePage) {
        val view = page.view
        fun active() = !page.destroyed && model.space.id == page.spaceId && (page.transient || model.tab?.id == page.tabId)
        view.setFindListener { index, count, _ -> page.matches = count; page.matchIndex = if (count == 0) 0 else index + 1 }
        view.setOnLongClickListener {
            val hit = view.hitTestResult
            val link = hit.extra
            if (link != null && Address.isWeb(link) && hit.type in setOf(WebView.HitTestResult.SRC_ANCHOR_TYPE,
                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE, WebView.HitTestResult.IMAGE_TYPE)) {
                model.showPagePrompt(Overlay.Link(link), page.tabId)
                true
            } else false
        }
        view.setOnScrollChangeListener { _, _, y, _, old ->
            if (active() && !page.transient && model.prefs.hideOnScroll && !model.finding) {
                if (y - old > 15 && y > 100) model.collapsed = true
                else if (old - y > 10 || y < 10) model.collapsed = false
            }
        }
        view.setDownloadListener { url, _, disposition, mime, _ ->
            if (active()) {
                if (page.isolated) model.tell("Exit Private Browsing to download a file.")
                else if (Address.isWeb(url)) model.showPagePrompt(
                    Overlay.DownloadRequest(url, URLUtil.guessFileName(url, disposition, mime), mime), page.tabId)
                else model.tell("This type of download is unavailable.")
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (page.popup && url == "about:blank") return false
                val web = Address.isWeb(url)
                if (!request.isForMainFrame || !active()) return !web
                if (!web) return handleAppLink(page, request, web = false)
                if (!request.hasGesture() || request.method != "GET") return false
                val host = Address.host(url)
                val route = model.prefs.route(host)
                if (!page.transient && route != null && route.spaceId != model.space.id) {
                    model.showSpace(route.spaceId)
                    model.navigate(url)
                    return true
                }
                if (route == null && handleAppLink(page, request, web = true)) return true
                if (page.transient) return false
                if (model.prefs.peek && model.tab?.placement != Placement.Open && host != page.topHost) {
                    model.overlay = Overlay.Peek(url)
                    return true
                }
                return false
            }
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (!request.isForMainFrame && page.filter.blocks(page.topHost, request.url.host.orEmpty())) {
                    page.blockedCount.incrementAndGet()
                    return WebResourceResponse("text/plain", "UTF-8", 204, "No Content", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                }
                return null
            }
            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                if (page.destroyed) return
                access.cancel(page)
                page.loading = true
                page.title = ""
                page.language = ""
                page.offered = false
                page.error = null
                page.topHost = Address.host(url)
                page.blockedCount.set(0)
                page.blocked = 0
                page.history()
                if (!page.transient) model.loaded(page.spaceId, page.tabId, url, "", false)
            }
            override fun onPageCommitVisible(v: WebView, url: String) {
                if (!page.destroyed && v.url == url) page.address = url
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) {
                if (!page.destroyed) {
                    page.history()
                    page.address = url
                    if (!page.transient) model.loaded(page.spaceId, page.tabId, url, page.title, false)
                }
            }
            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!page.destroyed && request.isForMainFrame) {
                    page.error = PageError(request.url.toString(), error.description.toString())
                    page.loading = false
                }
            }
            override fun onPageFinished(v: WebView, url: String) {
                if (page.destroyed || v.url != url) return
                page.loading = false
                page.progress = 100
                page.blocked = page.blockedCount.get()
                page.history()
                if (page.error == null && Address.isWeb(url)) {
                    page.address = url
                    page.title = v.title.orEmpty().ifBlank { Address.display(url) }
                    if (!page.transient) {
                        model.loaded(page.spaceId, page.tabId, url, page.title, true)
                        if (active() && !page.isolated && model.prefs.javaScript && model.prefs.offerTranslation) {
                            v.evaluateJavascript("(document.documentElement.lang || '').slice(0,16)") { value ->
                                if (!page.destroyed && v.url == url) page.language = java.util.Locale.forLanguageTag(value.trim('"')).language
                            }
                        }
                    }
                }
            }
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                release(page.tabId)
                if (model.tab?.id == page.tabId) model.tell("The page stopped responding.")
                return true
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, progress: Int) { page.progress = progress }
            override fun onReceivedTitle(v: WebView, title: String?) {
                if (page.destroyed || page.error != null || title.isNullOrBlank()) return
                page.title = title
                val url = v.url.orEmpty()
                if (!page.transient) model.loaded(page.spaceId, page.tabId, url, title, false)
            }
            override fun onReceivedIcon(v: WebView, icon: Bitmap?) {
                if (!page.destroyed && !page.transient && icon != null) favicons[page.tabId] = icon.asImageBitmap()
            }
            override fun onPermissionRequest(request: PermissionRequest) = access.media(page, request)
            override fun onPermissionRequestCanceled(request: PermissionRequest) = access.cancel(page, request, alreadyCancelled = true)
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
                access.location(page, origin, callback)
            override fun onGeolocationPermissionsHidePrompt() = access.cancelLocation(page)
            override fun onShowFileChooser(v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                if (!active() || page.isolated || !v.isShown) return false
                val source = v.url
                return chooseFiles(ValueCallback { selected ->
                    if (!page.destroyed) callback.onReceiveValue(selected?.takeIf { active() && v.url == source })
                }, params)
            }
            override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, result: Message): Boolean {
                if (!gesture || !active() || page.transient || v !== view || !v.isShown || !v.hasWindowFocus() ||
                    activity.isFinishing || activity.isDestroyed || model.setup || model.recovery ||
                    model.overlay != null || access.prompt != null || profileName(model.space) != page.profile) return false
                val transport = result.obj as? WebView.WebViewTransport ?: return false
                val owner = activity as? LifecycleOwner ?: return false
                // Give Chromium the very view the Quick Window displays. Chromium
                // owns its first navigation, POST body and window.opener connection.
                val window = Overlay.Peek("about:blank", external = true)
                val child = acquire(model.space, window.tab, page.dark, transient = true, popup = true)
                model.overlay = window
                transport.webView = child.view
                result.sendToTarget()
                // A popup can close before Compose attaches it to a frame. In that
                // case AndroidView.onRelease will never run.
                owner.lifecycleScope.launch {
                    snapshotFlow { (model.overlay as? Overlay.Peek)?.tab?.id }.first { it != child.tabId }
                    if (child.transient && pages[child.tabId] === child && child.view.parent == null) release(child.tabId)
                }
                return true
            }
            override fun onCloseWindow(window: WebView) {
                if (window === view && page.popup && page.transient && !page.destroyed &&
                    (model.overlay as? Overlay.Peek)?.tab?.id == page.tabId) model.overlay = null
            }
        }
    }
}
