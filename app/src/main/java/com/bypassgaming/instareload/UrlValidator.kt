package com.bypassgaming.instareload

import android.net.Uri

/** Strict Instagram-only URL checks (rejects youtube.com, youtu.be, facebook.com, fb.watch, ...). */
object UrlValidator {

    /** True only for instagram.com and its sub-domains (www., m., l., ...). */
    fun isInstagramHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return h == "instagram.com" || h.endsWith(".instagram.com")
    }

    /**
     * Returns a clean https URL when [input] points at Instagram, otherwise null.
     * The host is parsed, so "youtube.com/watch?v=instagram.com" is rejected.
     */
    fun normalizeInstagram(input: String): String? {
        var s = input.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        if (!s.contains("://")) s = "https://$s"
        if (s.startsWith("http://", ignoreCase = true)) s = "https://" + s.substring(7)
        val uri = try {
            Uri.parse(s)
        } catch (e: Exception) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        return if (isInstagramHost(uri.host)) s else null
    }
}
