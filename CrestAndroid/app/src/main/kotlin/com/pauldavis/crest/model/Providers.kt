// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import java.net.URLEncoder

val providerTriggers = listOf("After $ and a shortcut", "After a shortcut", "Never")

val providers = listOf(
    SiteSearch("g", "Google", Engine.Google.template),
    SiteSearch("ddg", "DuckDuckGo", Engine.DuckDuckGo.template),
    SiteSearch("b", "Bing", Engine.Bing.template),
    SiteSearch("yt", "YouTube", "https://www.youtube.com/results?search_query=%s"),
    SiteSearch("w", "Wikipedia", "https://en.wikipedia.org/w/index.php?search=%s"),
    SiteSearch("br", "Brave", Engine.Brave.template),
    SiteSearch("eco", "Ecosia", Engine.Ecosia.template),
    SiteSearch("k", "Kagi", Engine.Kagi.template),
    SiteSearch("sp", "Startpage", Engine.Startpage.template),
    SiteSearch("y", "Yahoo", Engine.Yahoo.template)
)

fun SiteSearch.valid(): Boolean =
    shortcut.matches(Regex("[a-z0-9_-]{1,20}")) && name.isNotBlank() && name.length <= 60 &&
        template.length < 2048 && template.startsWith("https://") &&
        template.count { it == '%' } >= 1 && template.contains("%s") &&
        !template.substringAfter("://").substringBefore('/').contains("%s") &&
        Address.isWeb(template.replace("%s", "sample"))

fun SiteSearch.search(query: String) = template.replace("%s", URLEncoder.encode(query.trim(), "UTF-8"))

/** An explicit provider search treats its argument as a query even if the query looks like a URL. */
fun Preferences.provider(input: String, viaTab: Boolean = false): SiteSearch? {
    val prefix = input.trimStart().substringBefore(' ')
    if (!viaTab && (shortcutMode == "Never" || ' ' !in input.trimStart())) return null
    val token = prefix.removePrefix("$")
    val personal = engines.firstOrNull { it.shortcut.equals(token, true) }
    if (personal != null) return personal
    if (!viaTab && shortcutMode == providerTriggers.first() && !prefix.startsWith("$")) return null
    return (providers + engines).firstOrNull { it.shortcut.equals(token, true) || (viaTab && it.name.equals(token, true)) }
}

fun Preferences.route(host: String) = routes.filter { host == it.host || host.endsWith("." + it.host) }
    .maxByOrNull { it.host.length }
