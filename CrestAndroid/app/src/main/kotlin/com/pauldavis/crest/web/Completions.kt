// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.web

import com.google.gson.JsonParser
import com.pauldavis.crest.model.*
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Suggestions are opt-in. Never submit an address, a provider shortcut, or private input.
 * Use no WebView cookies, referrer or profile data and ignore redirects. */
object Completions {
    fun eligible(space: Space, prefs: Preferences, text: String): Boolean {
        if (space.privateMode || !(space.suggestions ?: prefs.showSuggestions) || text.length !in 2..100) return false
        if (space.engine == null && prefs.custom != null) return false
        if (text.any { it in ":/@.?&=#\$\\\n" } || Address.direct(text) != null || prefs.provider(text) != null) return false
        return Calculator.result(text) == null
    }

    suspend fun fetch(engine: Engine, text: String): List<String> = withContext(Dispatchers.IO) {
        val endpoint = when (engine) {
            Engine.Google -> "https://suggestqueries.google.com/complete/search?client=firefox&q="
            Engine.DuckDuckGo -> "https://duckduckgo.com/ac/?type=list&q="
            Engine.Bing -> "https://api.bing.com/osjson.aspx?query="
            else -> return@withContext emptyList()
        }
        runCatching {
            val connection = URL(endpoint + URLEncoder.encode(text, "UTF-8")).openConnection() as HttpsURLConnection
            try {
                connection.connectTimeout = 1800
                connection.readTimeout = 1800
                connection.useCaches = false
                connection.instanceFollowRedirects = false
                if (connection.responseCode != 200 || connection.contentLength > 65_536) return@runCatching emptyList()
                val response = connection.inputStream.bufferedReader().use { reader ->
                    val buffer = CharArray(65_536)
                    var total = 0
                    while (total < buffer.size) {
                        val count = reader.read(buffer, total, buffer.size - total)
                        if (count < 0) break
                        total += count
                    }
                    String(buffer, 0, total)
                }
                parse(response, text)
            } finally { connection.disconnect() }
        }.getOrDefault(emptyList())
    }

    fun parse(raw: String, query: String): List<String> = runCatching {
        val values = JsonParser.parseString(raw).asJsonArray[1].asJsonArray
        values.mapNotNull { if (it.isJsonPrimitive && it.asJsonPrimitive.isString) it.asString.trim() else null }
            .filter { it.length in 1..160 && !it.equals(query, true) }.distinct().take(4)
    }.getOrDefault(emptyList())
}
