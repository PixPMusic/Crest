// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import java.net.IDN
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

enum class Engine(val label: String, val template: String) {
    Google("Google", "https://www.google.com/search?q=%s"),
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    Bing("Bing", "https://www.bing.com/search?q=%s"),
    Brave("Brave", "https://search.brave.com/search?q=%s"),
    Ecosia("Ecosia", "https://www.ecosia.org/search?q=%s"),
    Kagi("Kagi", "https://kagi.com/search?q=%s"),
    Startpage("Startpage", "https://www.startpage.com/sp/search?query=%s"),
    Yahoo("Yahoo", "https://search.yahoo.com/search?p=%s")
}

object Address {
    private val web = Regex("^https?://", RegexOption.IGNORE_CASE)
    private val rejectedAddress = Regex("""^(?:https?:|[^/\s?#@:]*:[^/\s?#]*@)""", RegexOption.IGNORE_CASE)

    fun fromInput(input: String, engine: Engine, custom: String? = null): String? {
        val value = input.trim()
        if (value.isEmpty()) return null
        direct(value)?.let { return it.takeIf(::isWeb) }
        // A rejected address (including embedded credentials) is never a search.
        if (rejectedAddress.containsMatchIn(value)) return null
        val template = custom?.takeIf { "%s" in it && isWeb(it.replace("%s", "test")) } ?: engine.template
        return template.replace("%s", URLEncoder.encode(value, "UTF-8")).takeIf(::isWeb)
    }

    // Browser URLs can contain literal punctuation in their path, query or
    // fragment. Never repair the authority or reinterpret a user-info field.
    private val unescaped = Regex("""[\[\]{}|^`"<>]|%(?![0-9a-fA-F]{2})""")
    private fun parsed(raw: String): URI? = runCatching {
        val suffix = raw.indexOfAny(charArrayOf('/', '?', '#'), raw.indexOf("://") + 3)
        if (suffix < 0) URI(raw) else URI(raw.take(suffix) + unescaped.replace(raw.drop(suffix)) {
            "%" + it.value.first().code.toString(16).uppercase(Locale.ROOT)
        })
    }.getOrNull()

    fun direct(input: String): String? {
        val text = input.trim()
        if (text.isBlank() || text.any { it.isWhitespace() }) return null
        val explicit = web.containsMatchIn(text)
        val raw = if (explicit) text else "https://$text"
        val parsed = parsed(raw) ?: return null
        if (parsed.rawUserInfo != null || parsed.port > 65535) return null
        val host = parsed.host ?: run {
            val unicode = parsed.rawAuthority ?: return null
            val ascii = runCatching { IDN.toASCII(unicode, IDN.USE_STD3_ASCII_RULES) }.getOrNull() ?: return null
            if (ascii == unicode) return null
            return direct(text.replaceFirst(unicode, ascii))
        }
        if (!explicit && '.' !in host && host != "localhost" && !host.startsWith("[")) return null
        return parsed.toASCIIString()
    }

    fun routeHost(input: String): String? {
        val address = direct(input.trim()) ?: return null
        return host(address).removeSuffix(".").takeIf { it.isNotBlank() && it.length <= 253 }
    }

    fun isWeb(url: String) = url.length <= 8192 && web.containsMatchIn(url) && (direct(url)?.length ?: Int.MAX_VALUE) <= 8192
    fun host(url: String) = parsed(url)?.host.orEmpty().lowercase(Locale.ROOT)
    fun display(url: String, full: Boolean = false): String =
        if (full) url else host(url).removePrefix("www.").ifEmpty { url }

    /** The core owns both Super Copy and Markdown escaping. */
    fun forCopy(url: String, clearTracking: Boolean, title: String? = null) =
        CrestCore.link(url, title, clearTracking)
}
