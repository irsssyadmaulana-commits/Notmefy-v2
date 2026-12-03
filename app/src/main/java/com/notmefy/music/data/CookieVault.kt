package com.notmefy.music.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

class CookieVault(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("notmefy_cookie_vault", Context.MODE_PRIVATE)

    fun saveCookie(rawCookie: String) {
        prefs.edit().putString("yt_cookie", rawCookie.trim()).apply()
    }

    fun getCookie(): String {
        return prefs.getString("yt_cookie", "") ?: ""
    }

    fun clearCookie() {
        prefs.edit().remove("yt_cookie").apply()
    }

    fun hasCookie(): Boolean = getCookie().isNotBlank()

    fun saveVisitorData(visitorData: String) {
        if (visitorData.isNotBlank()) {
            prefs.edit().putString("yt_visitor_data", visitorData).apply()
        }
    }

    fun getVisitorData(): String {
        return prefs.getString("yt_visitor_data", "") ?: ""
    }

    fun buildSapisidHash(origin: String = "https://music.youtube.com"): String? {
        val cookie = getCookie()
        if (cookie.isBlank()) return null

        val sapisid = extractCookieValue(cookie, "__Secure-3PAPISID")
            ?: extractCookieValue(cookie, "SAPISID")
            ?: return null

        val timestamp = System.currentTimeMillis() / 1000L
        val payload = "$timestamp $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(payload.toByteArray(Charsets.UTF_8))
        val hexHash = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestamp}_$hexHash"
    }

    private fun extractCookieValue(cookieHeader: String, key: String): String? {
        return cookieHeader.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter("=")
            ?.trim()
    }
}
