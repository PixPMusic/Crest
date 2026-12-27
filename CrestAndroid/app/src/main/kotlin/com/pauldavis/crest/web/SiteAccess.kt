// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.web

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import androidx.compose.runtime.*
import com.pauldavis.crest.BrowserModel
import com.pauldavis.crest.model.*

/** One pending decision at a time. WebView and Android permissions are independent:
 * an allowed origin still needs an Android grant, and neither survives a change of owner. */
class SiteAccess(private val activity: Activity, private val model: BrowserModel,
                 private val requestAndroid: (Array<String>) -> Unit) {
    class Request(val page: LivePage, val token: Any, val site: String, val resources: Set<Capability>,
                  val reply: (Boolean) -> Unit)
    private var pending: Request? = null
    private var awaitingSystem = false
    private var rememberApproval = false
    var prompt by mutableStateOf<Request?>(null)
        private set

    fun media(page: LivePage, request: PermissionRequest) {
        val requested = request.resources
        val capabilities = requested.map { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Capability.Camera
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Capability.Microphone
                else -> { request.deny(); return }
            }
        }.toSet()
        begin(page, request, request.origin.toString(), capabilities) { allowed ->
            if (allowed) request.grant(requested) else request.deny()
        }
    }

    fun location(page: LivePage, origin: String, callback: GeolocationPermissions.Callback) {
        begin(page, callback, origin, setOf(Capability.Location)) { allowed ->
            // WebView must never retain a parallel permission store.
            callback.invoke(origin, allowed, false)
        }
    }

    private fun active(request: Request): Boolean = with(request.page) {
        !destroyed && !isolated && !transient && !activity.isFinishing && !activity.isDestroyed &&
            model.space.id == spaceId && model.tab?.id == tabId && view.isShown && !model.setup &&
            model.overlay == null && error == null && view.certificate != null &&
            SitePermissions.origin(view.url.orEmpty()) == request.site
    }

    private fun begin(page: LivePage, token: Any, origin: String, resources: Set<Capability>, reply: (Boolean) -> Unit) {
        val site = SitePermissions.origin(origin)
        if (site == null || pending != null || awaitingSystem) { reply(false); return }
        val request = Request(page, token, site, resources, reply)
        if (!active(request)) { reply(false); return }
        val decision = SitePermissions.decide(model.profile, page.address, site, resources)
        if (decision == SiteDecision.Block) { reply(false); return }
        pending = request
        if (decision == SiteDecision.Allow) respond(true, false) else prompt = request
    }

    private fun androidName(resource: Capability) = when (resource) {
        Capability.Camera -> Manifest.permission.CAMERA
        Capability.Microphone -> Manifest.permission.RECORD_AUDIO
        Capability.Location -> Manifest.permission.ACCESS_COARSE_LOCATION
    }

    private fun missing(request: Request) = request.resources.map(::androidName).filter {
        activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
    }

    fun respond(allow: Boolean, remember: Boolean) {
        val request = pending ?: return
        if (awaitingSystem) return
        prompt = null
        if (!active(request)) { finish(false, false); return }
        if (!allow) { finish(false, remember); return }
        val needed = missing(request)
        if (needed.isEmpty()) { finish(true, remember); return }
        awaitingSystem = true
        rememberApproval = remember
        runCatching { requestAndroid(needed.toTypedArray()) }.onFailure {
            awaitingSystem = false
            finish(false, false)
        }
    }

    fun onAndroidResult() {
        awaitingSystem = false
        val request = pending ?: return
        val approved = active(request) && missing(request).isEmpty()
        finish(approved, approved && rememberApproval)
    }

    fun cancel(page: LivePage, token: Any? = null, alreadyCancelled: Boolean = false) {
        val request = pending ?: return
        if (request.page != page || (token != null && request.token !== token)) return
        if (alreadyCancelled) { prompt = null; pending = null } else finish(false, false)
    }

    fun cancelLocation(page: LivePage) {
        if (pending?.resources == setOf(Capability.Location)) cancel(page, alreadyCancelled = true)
    }

    private fun finish(allow: Boolean, remember: Boolean) {
        val request = pending ?: return
        prompt = null
        pending = null
        val valid = active(request)
        if (remember && valid) model.editSpace(model.profile.id) {
            SitePermissions.set(it, request.site, request.resources, if (allow) SiteDecision.Allow else SiteDecision.Block)
        }
        request.reply(allow && valid)
    }
}
