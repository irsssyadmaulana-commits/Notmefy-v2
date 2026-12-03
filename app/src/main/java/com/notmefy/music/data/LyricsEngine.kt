package com.notmefy.music.data

import com.notmefy.music.model.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class LyricsEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetchSyncedLyrics(title: String, artist: String): List<LyricLine> =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.replace(Regex("\\(.*?\\)|\\[.*?\\]"), "").trim()
            val cleanArtist = artist.split(",", "&", "feat.").firstOrNull()?.trim().orEmpty()

            try {
                val url = "https://lrclib.net/api/search?track_name=${
                    URLEncoder.encode(cleanTitle, "UTF-8")
                }&artist_name=${URLEncoder.encode(cleanArtist, "UTF-8")}"

                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "NotmefyAndroid/1.0")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONArray(resp.body?.string().orEmpty())
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val synced = item.optString("syncedLyrics")
                            if (synced.isNotBlank()) {
                                return@withContext parseLrc(synced)
                            }
                        }
                        val plain = arr.optJSONObject(0)?.optString("plainLyrics").orEmpty()
                        if (plain.isNotBlank()) {
                            return@withContext plain.lines().mapIndexed { idx, line ->
                                LyricLine(timeMs = idx * 3500L, originalText = line)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
            emptyList()
        }

    suspend fun translateLyricsToIndonesian(lines: List<LyricLine>): List<LyricLine> =
        withContext(Dispatchers.IO) {
            lines.map { line ->
                if (line.originalText.isBlank()) {
                    line
                } else {
                    val translated = translateSingleLine(line.originalText)
                    line.copy(translatedText = translated)
                }
            }
        }

    private fun translateSingleLine(text: String): String {
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url =
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=id&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val outer = JSONArray(resp.body?.string().orEmpty())
                    val sentences = outer.optJSONArray(0) ?: return text
                    val sb = StringBuilder()
                    for (i in 0 until sentences.length()) {
                        sb.append(sentences.optJSONArray(i)?.optString(0).orEmpty())
                    }
                    sb.toString().ifBlank { text }
                } else text
            }
        } catch (_: Exception) {
            text
        }
    }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("\\[(\\d{2}):(\\d{2})\\.(\\d{2,3})\\](.*)")
        val list = mutableListOf<LyricLine>()
        for (rawLine in lrc.lines()) {
            val match = regex.find(rawLine.trim()) ?: continue
            val min = match.groupValues[1].toLongOrNull() ?: 0L
            val sec = match.groupValues[2].toLongOrNull() ?: 0L
            val fracStr = match.groupValues[3]
            val ms = if (fracStr.length == 2) {
                (fracStr.toLongOrNull() ?: 0L) * 10L
            } else {
                fracStr.toLongOrNull() ?: 0L
            }
            val text = match.groupValues[4].trim()
            if (text.isNotBlank()) {
                list.add(LyricLine(timeMs = (min * 60_000L) + (sec * 1000L) + ms, originalText = text))
            }
        }
        return list
    }
}
