// SPDX-License-Identifier: MPL-2.0
package com.pauldavis.crest.web

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.pauldavis.crest.model.Address

/** A web page may supply a destination, never the Android operation used to open it. */
class SlackLink private constructor(private val destination: Uri) {
    companion object {
        private const val PACKAGE = "com.Slack"

        fun from(uri: Uri): SlackLink? {
            val raw = uri.toString()
            if (raw.length > 8192 || raw.any { it.isISOControl() }) return null
            val target = when (uri.scheme) {
                "slack" -> uri
                "intent" -> {
                    if (!raw.startsWith("intent://") || "#Intent;" !in raw) return null
                    val parsed = runCatching { Intent.parseUri(raw, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
                    if (parsed.selector != null || parsed.component != null || parsed.action != Intent.ACTION_VIEW ||
                        (parsed.`package` != null && parsed.`package` != PACKAGE)) return null
                    if (parsed.data?.scheme == "https" && parsed.`package` != PACKAGE) return null
                    parsed.data ?: return null
                }
                else -> return null
            }
            return target.takeIf(::supported)?.let(::SlackLink)
        }

        private fun supported(uri: Uri): Boolean {
            if (uri.scheme == "slack") return uri.toString().startsWith("slack://") && uri.userInfo == null
            if (uri.scheme != "https" || !Address.isWeb(uri.toString())) return false
            val host = Address.host(uri.toString())
            return host == "slack.com" || host.endsWith(".slack.com")
        }
    }

    // Rebuild from scratch so flags, extras and fallback URLs never cross the app boundary.
    internal fun intent(clearTracking: Boolean): Intent? {
        val clean = Address.forCopy(destination.toString(), clearTracking).toUri()
        if (!supported(clean) || clean.scheme != destination.scheme) return null
        return Intent(Intent.ACTION_VIEW, clean).setPackage(PACKAGE).addCategory(Intent.CATEGORY_BROWSABLE)
    }
}
