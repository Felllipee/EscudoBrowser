package com.example.adblock

import android.net.Uri
import java.net.URLEncoder

object UrlHelper {

    private val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val domainPattern = Regex("""^([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(/.*)?$""")

    fun normalizeInputToUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""

        // If user pasted text containing an http/https URL (e.g., shared link with title), extract it
        val embeddedMatch = urlRegex.find(trimmed)
        if (embeddedMatch != null) {
            return embeddedMatch.value
        }

        // Direct scheme already present
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }

        // Localhost or IP address
        if (trimmed.startsWith("localhost", ignoreCase = true) ||
            Regex("""^\d{1,3}(\.\d{1,3}){3}(:\d+)?(/.*)?$""").matches(trimmed)
        ) {
            return "http://$trimmed"
        }

        // Looks like a domain without scheme (no spaces, has dot + TLD)
        if (!trimmed.contains(" ") && domainPattern.matches(trimmed)) {
            return "https://$trimmed"
        }

        // Otherwise treat as web search on DuckDuckGo (privacy-friendly)
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return "https://duckduckgo.com/?q=$encoded"
    }

    fun displayHostOrUrl(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = Uri.parse(url)
            uri.host?.removePrefix("www.") ?: url
        } catch (_: Exception) {
            url
        }
    }

    fun isHttps(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    fun faviconUrl(url: String): String {
        val host = displayHostOrUrl(url)
        if (host.isBlank()) return ""
        return "https://www.google.com/s2/favicons?domain=$host&sz=128"
    }
}
