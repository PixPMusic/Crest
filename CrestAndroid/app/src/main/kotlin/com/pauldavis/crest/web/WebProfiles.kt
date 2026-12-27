// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:Suppress("RequiresFeature")
package com.pauldavis.crest.web

import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pauldavis.crest.model.Space

/** Names are never recycled for private sessions. No private operation can use the default
 * cookie jar, even when a WebView provider lacks multi-profile support. */
@MainThread
internal object WebProfiles {
    val supported get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    fun name(space: Space) = (if (space.privateMode) "temporary-" else "space-") + space.profileId

    fun attach(view: WebView, space: Space) {
        check(supported) { "Separate Spaces require WebView profiles" }
        WebViewCompat.setProfile(view, name(space))
    }

    /** Some WebView providers will not delete an already loaded profile until process exit.
     * Wipe its storage immediately. The next cold start removes the empty orphan. */
    fun discard(name: String, complete: () -> Unit = {}) {
        check(supported)
        require(name.startsWith("temporary-") || name.startsWith("space-"))
        val deleted = runCatching { ProfileStore.getInstance().deleteProfile(name) }.getOrDefault(false)
        if (deleted) complete() else clear(name, null, complete = complete)
    }

    fun clear(name: String, host: String?, clearLegacyCache: () -> Unit = {}, complete: () -> Unit): Boolean {
        if (!supported) return false
        val profile = ProfileStore.getInstance().getProfile(name)
        if (profile == null) { complete(); return true }
        val storage = profile.webStorage
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
            if (host == null) WebStorageCompat.deleteBrowsingData(storage, complete)
            else WebStorageCompat.deleteBrowsingDataForSite(storage, host, complete)
        } else if (host == null) {
            storage.deleteAllData()
            clearLegacyCache()
            profile.cookieManager.removeAllCookies { complete() }
        } else return false
        return true
    }
}
