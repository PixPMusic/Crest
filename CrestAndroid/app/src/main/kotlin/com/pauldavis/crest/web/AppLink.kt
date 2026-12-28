// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest.web

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import com.pauldavis.crest.model.Address

/** A page supplies the destination. Crest builds the operation and Android selects the handler. */
class AppLink private constructor(
    private val destination: Uri,
    private val target: String?,
    val fallback: String?,
) {
    companion object {
        private const val SLACK = "com.Slack"
        private val scheme = Regex("[a-z][a-z0-9+.\\-]*")
        private val packageName = Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
        private val internal = setOf("about", "android-app", "android.resource", "blob", "chrome", "chrome-extension",
            "chrome-native", "content", "data", "file", "filesystem", "ftp", "intent", "javascript", "jar",
            "resource", "view-source", "ws", "wss")

        fun from(uri: Uri): AppLink? {
            val raw = uri.toString()
            if (raw.length > 8192 || raw.any { it.isISOControl() }) return null
            val wrapped = uri.scheme == "intent"
            val parsed = if (wrapped) {
                if (!raw.startsWith("intent://") || "#Intent;" !in raw) return null
                val intent = runCatching { Intent.parseUri(raw, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
                if (intent.selector != null || intent.component != null || intent.action != Intent.ACTION_VIEW ||
                    intent.data == null) return null
                intent
            } else null
            val data = (parsed?.data ?: uri).normalizeScheme()
            val protocol = data.scheme ?: return null
            val requested = parsed?.`package`
            if (requested != null && !packageName.matches(requested)) return null
            if (!scheme.matches(protocol) || protocol in internal || data.userInfo != null ||
                data.encodedSchemeSpecificPart.isNullOrBlank()) return null
            if (protocol == "slack" && (!data.toString().startsWith("slack://") ||
                    requested != null && requested != SLACK)) return null
            val web = protocol == "https" || protocol == "http"
            if (web && !Address.isWeb(data.toString())) return null
            if (web && requested == SLACK) {
                val host = Address.host(data.toString())
                if (protocol != "https" || host != "slack.com" && !host.endsWith(".slack.com")) return null
            }
            val fallback = parsed?.getStringExtra("browser_fallback_url")?.takeIf(Address::isWeb)
            return AppLink(data, if (protocol == "slack") SLACK else requested,
                fallback ?: data.toString().takeIf { web })
        }

        // A general browser (including Crest itself) must never count as the app for a site.
        private fun verifiedHandler(context: Context, uri: Uri): String? {
            if (uri.scheme != "https") return null
            val query = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
            val resolved = context.packageManager.resolveActivity(query,
                PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER) ?: return null
            val info = resolved.activityInfo ?: return null
            if (!info.exported || info.packageName == context.packageName || info.packageName == "android") return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val state = try {
                    context.getSystemService(DomainVerificationManager::class.java)
                        ?.getDomainVerificationUserState(info.packageName)
                } catch (_: PackageManager.NameNotFoundException) { null }
                catch (_: SecurityException) { null }
                val host = Address.host(uri.toString())
                if (state == null || !state.isLinkHandlingAllowed || state.hostToStateMap.none { (domain, status) ->
                        status == DomainVerificationUserState.DOMAIN_STATE_VERIFIED &&
                            (host == domain || domain.startsWith("*.") && host.endsWith(domain.drop(1)))
                    }) return null
            } else {
                val filter = resolved.filter ?: return null
                if (filter.countDataAuthorities() == 0 || !filter.hasDataAuthority(uri)) return null
            }
            return info.packageName
        }
    }

    val web get() = destination.scheme == "https" || destination.scheme == "http"
    val actionLabel get() = when (destination.scheme) {
        "tel" -> "Open dialer"
        "sms", "smsto", "mms", "mmsto" -> "Compose message"
        "mailto" -> "Compose email"
        "geo" -> "Open map"
        else -> if (target == SLACK) "Open Slack" else "Open app"
    }
    val description get() = if (web) Address.host(destination.toString()) else destination.scheme.orEmpty() + ":"

    fun resolve(context: Context): AppLink? {
        if (target == context.packageName) return null
        if (!web) return this
        val handler = verifiedHandler(context, destination) ?: return null
        if (target != null && handler != target) return null
        return AppLink(destination, handler, fallback)
    }

    // Never forward an intent's action, flags, selector, component, fallback or extras.
    fun intent(clearTracking: Boolean): Intent? {
        val clean = Address.forCopy(destination.toString(), clearTracking).toUri()
        if (clean.scheme != destination.scheme || (web && (target == null ||
                Address.host(clean.toString()) != Address.host(destination.toString())))) return null
        val action = when (clean.scheme) {
            "tel" -> Intent.ACTION_DIAL
            "mailto", "sms", "smsto", "mms", "mmsto" -> Intent.ACTION_SENDTO
            else -> Intent.ACTION_VIEW
        }
        return Intent(action, clean).apply {
            if (action == Intent.ACTION_VIEW) addCategory(Intent.CATEGORY_BROWSABLE)
            if (target != null) setPackage(target)
            if (web && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        }
    }
}
