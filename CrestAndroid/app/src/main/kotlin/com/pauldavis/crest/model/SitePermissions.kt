// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import java.net.URI
import java.util.Locale

enum class Capability(val title: String) {
    Camera("Camera"), Microphone("Microphone"), Location("Approximate location")
}

enum class SiteDecision { Ask, Allow, Block }

/** Permission choices belong to an HTTPS origin (including its port) within one profile.
 * A sibling subdomain, embedded origin or private session cannot inherit an allow decision. */
object SitePermissions {
    fun origin(url: String): String? {
        if (!url.startsWith("https://", true) || !Address.isWeb(url)) return null
        val uri = URI(Address.direct(url) ?: return null)
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val port = when (uri.port) {
            -1, 443 -> ""
            in 1..65535 -> ":${uri.port}"
            else -> return null
        }
        return "https://$host$port"
    }

    fun decide(profile: Space, current: String, requesting: String, resources: Set<Capability>): SiteDecision {
        val site = origin(current) ?: return SiteDecision.Block
        if (profile.privateMode || resources.isEmpty() || site != origin(requesting)) return SiteDecision.Block
        val choices = resources.map { profile.permissions[site]?.get(it) ?: SiteDecision.Ask }
        return when {
            SiteDecision.Block in choices -> SiteDecision.Block
            SiteDecision.Ask in choices -> SiteDecision.Ask
            else -> SiteDecision.Allow
        }
    }

    fun set(profile: Space, site: String, resources: Set<Capability>, value: SiteDecision): Space {
        if (profile.privateMode || profile.parentId != null || resources.isEmpty() || origin(site) != site) return profile
        val choices = profile.permissions[site].orEmpty().toMutableMap()
        resources.forEach { if (value == SiteDecision.Ask) choices.remove(it) else choices[it] = value }
        val updated = if (choices.isEmpty()) profile.permissions - site else profile.permissions + (site to choices)
        return profile.copy(permissions = updated)
    }
}
