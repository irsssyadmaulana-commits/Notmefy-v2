package com.notmefy.music.data

import com.notmefy.music.model.MusicShelf
import com.notmefy.music.model.StreamInfo
import com.notmefy.music.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class InnerTubeClient(private val cookieVault: CookieVault) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val webUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val androidMusicUserAgent =
        "com.google.android.apps.youtube.music/7.16.53 (Linux; U; Android 14; en_US) gzip"

    private val pipedMirrors = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee"
    )

    suspend fun ensureVisitorData(): String = withContext(Dispatchers.IO) {
        val cached = cookieVault.getVisitorData()
        if (cached.isNotBlank()) return@withContext cached

        try {
            val req = Request.Builder()
                .url("https://music.youtube.com/")
                .header("User-Agent", webUserAgent)
                .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val regex = Regex("\"VISITOR_DATA\":\"([^\"]+)\"")
                val match = regex.find(html)?.groupValues?.getOrNull(1).orEmpty()
                if (match.isNotBlank()) {
                    cookieVault.saveVisitorData(match)
                    return@withContext match
                }
            }
        } catch (_: Exception) {
        }
        ""
    }

    suspend fun fetchAutoHomeAndCharts(): List<MusicShelf> = withContext(Dispatchers.IO) {
        ensureVisitorData()
        val shelves = mutableListOf<MusicShelf>()

        // 1. If YouTube Cookie is configured, auto-sync Personal Liked Music first
        if (cookieVault.hasCookie()) {
            val likedTracks = browseTracks("FEmusic_liked_videos", "Liked on YouTube Music")
            if (likedTracks.isNotEmpty()) {
                shelves.add(
                    MusicShelf(
                        title = "Your YouTube Music Likes (Cookie Synced)",
                        subtitle = "Auto-synced directly from your YT Music account",
                        tracks = likedTracks.take(20)
                    )
                )
            }
        }

        // 2. Auto-fetch YouTube Music Home Feed
        val homeTracks = browseTracks("FEmusic_home", "YT Music Quick Picks")
        if (homeTracks.isNotEmpty()) {
            shelves.add(
                MusicShelf(
                    title = "Auto Quick Picks",
                    subtitle = "Live recommendations from YouTube Music",
                    tracks = homeTracks.take(18)
                )
            )
        }

        // 3. Auto-fetch YouTube Music Charts (Indonesia & Global)
        val chartTracks = browseTracks("FEmusic_charts", "YT Music Charts")
        if (chartTracks.isNotEmpty()) {
            shelves.add(
                MusicShelf(
                    title = "Top Charts Radar",
                    subtitle = "Auto-updated trending hits",
                    tracks = chartTracks.take(18)
                )
            )
        }

        // 4. Auto-fetch New Releases
        val newReleaseTracks = browseTracks("FEmusic_new_releases", "New Releases")
        if (newReleaseTracks.isNotEmpty()) {
            shelves.add(
                MusicShelf(
                    title = "Fresh Releases",
                    subtitle = "Newest drops on YouTube Music",
                    tracks = newReleaseTracks.take(16)
                )
            )
        }

        // 5. Fallback automatic trending feed if network blocks WEB_REMIX browse
        if (shelves.isEmpty()) {
            val trending = fetchPipedTrending()
            if (trending.isNotEmpty()) {
                shelves.add(
                    MusicShelf(
                        title = "Trending Music Radar",
                        subtitle = "Auto-synced live music stream",
                        tracks = trending
                    )
                )
            }
        }

        shelves
    }

    suspend fun searchSongs(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        ensureVisitorData()

        // Try direct InnerTube YT Music Song Search first
        try {
            val bodyJson = buildWebRemixContext().apply {
                put("query", query)
                put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
            }
            val raw = postInnerTube("search", bodyJson)
            if (raw != null) {
                val parsed = mutableListOf<Track>()
                extractTracksRecursive(JSONObject(raw), "Search: $query", parsed)
                val distinct = parsed.distinctBy { it.videoId }
                if (distinct.isNotEmpty()) return@withContext distinct
            }
        } catch (_: Exception) {
        }

        // Fallback to Piped Music Search API
        for (mirror in pipedMirrors) {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val req = Request.Builder()
                    .url("$mirror/search?q=$encoded&filter=music_songs")
                    .header("User-Agent", webUserAgent)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val items = json.optJSONArray("items") ?: JSONArray()
                        val results = mutableListOf<Track>()
                        for (i in 0 until items.length()) {
                            val item = items.optJSONObject(i) ?: continue
                            val url = item.optString("url")
                            val videoId = url.substringAfter("v=", "").take(11)
                            if (videoId.length == 11) {
                                results.add(
                                    Track(
                                        videoId = videoId,
                                        title = item.optString("title", "Unknown Track"),
                                        artist = item.optString("uploaderName", "YouTube Music"),
                                        durationText = formatDuration(item.optLong("duration", 210)),
                                        thumbnailUrl = item.optString(
                                            "thumbnail",
                                            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                                        ),
                                        shelf = "Search"
                                    )
                                )
                            }
                        }
                        if (results.isNotEmpty()) return@withContext results
                    }
                }
            } catch (_: Exception) {
            }
        }

        emptyList()
    }

    suspend fun fetchUpNextRadio(videoId: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val bodyJson = buildWebRemixContext().apply {
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
            }
            val raw = postInnerTube("next", bodyJson) ?: return@withContext emptyList()
            val list = mutableListOf<Track>()
            extractTracksRecursive(JSONObject(raw), "Auto Radio", list)
            return@withContext list.filter { it.videoId != videoId }.distinctBy { it.videoId }.take(15)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun resolveAudioStream(videoId: String): StreamInfo? = withContext(Dispatchers.IO) {
        // Strategy 1: Direct InnerTube ANDROID_MUSIC Player API
        try {
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "ANDROID_MUSIC")
                        put("clientVersion", "7.16.53")
                        put("androidSdkVersion", 34)
                        put("hl", "en")
                        put("gl", "ID")
                    })
                })
            }

            val reqBuilder = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/player?prettyPrint=false")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("User-Agent", androidMusicUserAgent)
                .header("X-YouTube-Client-Name", "21")
                .header("X-YouTube-Client-Version", "7.16.53")

            val cookie = cookieVault.getCookie()
            if (cookie.isNotBlank()) {
                reqBuilder.header("Cookie", cookie)
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val streamingData = root.optJSONObject("streamingData")
                    val adaptive = streamingData?.optJSONArray("adaptiveFormats")
                    if (adaptive != null) {
                        var bestUrl: String? = null
                        var bestBitrate = 0
                        var bestMime = "audio/mp4"

                        for (i in 0 until adaptive.length()) {
                            val fmt = adaptive.optJSONObject(i) ?: continue
                            val mime = fmt.optString("mimeType")
                            val url = fmt.optString("url")
                            if (mime.startsWith("audio/") && url.isNotBlank()) {
                                val bitrate = fmt.optInt("bitrate", 0)
                                if (bitrate > bestBitrate) {
                                    bestBitrate = bitrate
                                    bestUrl = url
                                    bestMime = mime
                                }
                            }
                        }

                        if (!bestUrl.isNullOrBlank()) {
                            return@withContext StreamInfo(
                                videoId = videoId,
                                audioUrl = bestUrl,
                                bitrateKbps = bestBitrate / 1000,
                                mimeType = bestMime,
                                userAgent = androidMusicUserAgent,
                                cookieHeader = cookie.ifBlank { null }
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Strategy 2: Piped Streams API automatic fallback
        for (mirror in pipedMirrors) {
            try {
                val req = Request.Builder()
                    .url("$mirror/streams/$videoId")
                    .header("User-Agent", webUserAgent)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val audioStreams = json.optJSONArray("audioStreams") ?: JSONArray()
                        var bestUrl: String? = null
                        var bestBitrate = 0
                        var bestMime = "audio/webm"
                        for (i in 0 until audioStreams.length()) {
                            val s = audioStreams.optJSONObject(i) ?: continue
                            val url = s.optString("url")
                            val bitrate = s.optInt("bitrate", 0)
                            if (url.isNotBlank() && bitrate > bestBitrate) {
                                bestBitrate = bitrate
                                bestUrl = url
                                bestMime = s.optString("mimeType", "audio/webm")
                            }
                        }
                        if (!bestUrl.isNullOrBlank()) {
                            return@withContext StreamInfo(
                                videoId = videoId,
                                audioUrl = bestUrl,
                                bitrateKbps = bestBitrate / 1000,
                                mimeType = bestMime,
                                userAgent = webUserAgent,
                                cookieHeader = null
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        null
    }

    private fun browseTracks(browseId: String, shelfName: String): List<Track> {
        return try {
            val payload = buildWebRemixContext().apply {
                put("browseId", browseId)
            }
            val raw = postInnerTube("browse", payload) ?: return emptyList()
            val results = mutableListOf<Track>()
            extractTracksRecursive(JSONObject(raw), shelfName, results)
            results.distinctBy { it.videoId }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchPipedTrending(): List<Track> {
        for (mirror in pipedMirrors) {
            try {
                val req = Request.Builder()
                    .url("$mirror/trending?region=ID")
                    .header("User-Agent", webUserAgent)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONArray(resp.body?.string().orEmpty())
                        val list = mutableListOf<Track>()
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val videoId = item.optString("url").substringAfter("v=", "").take(11)
                            if (videoId.length == 11) {
                                list.add(
                                    Track(
                                        videoId = videoId,
                                        title = item.optString("title", "Trending Track"),
                                        artist = item.optString("uploaderName", "YouTube Music"),
                                        durationText = formatDuration(item.optLong("duration", 200)),
                                        thumbnailUrl = item.optString(
                                            "thumbnail",
                                            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                                        ),
                                        shelf = "Trending"
                                    )
                                )
                            }
                        }
                        if (list.isNotEmpty()) return list.take(20)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return emptyList()
    }

    private fun buildWebRemixContext(): JSONObject {
        val visitorData = cookieVault.getVisitorData()
        return JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20241127.01.00")
                    put("hl", "en")
                    put("gl", "ID")
                    if (visitorData.isNotBlank()) {
                        put("visitorData", visitorData)
                    }
                })
            })
        }
    }

    private fun postInnerTube(endpoint: String, payload: JSONObject): String? {
        val reqBuilder = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("User-Agent", webUserAgent)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20241127.01.00")

        val visitorData = cookieVault.getVisitorData()
        if (visitorData.isNotBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }

        val cookie = cookieVault.getCookie()
        if (cookie.isNotBlank()) {
            reqBuilder.header("Cookie", cookie)
            cookieVault.buildSapisidHash()?.let { auth ->
                reqBuilder.header("Authorization", auth)
                reqBuilder.header("X-Origin", "https://music.youtube.com")
            }
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            return if (resp.isSuccessful) resp.body?.string() else null
        }
    }

    private fun extractTracksRecursive(node: Any?, shelf: String, out: MutableList<Track>) {
        when (node) {
            is JSONObject -> {
                if (node.has("musicResponsiveListItemRenderer")) {
                    parseResponsiveItem(node.getJSONObject("musicResponsiveListItemRenderer"), shelf)?.let {
                        out.add(it)
                    }
                }
                if (node.has("musicTwoRowItemRenderer")) {
                    parseTwoRowItem(node.getJSONObject("musicTwoRowItemRenderer"), shelf)?.let {
                        out.add(it)
                    }
                }
                if (node.has("playlistPanelVideoRenderer")) {
                    parsePlaylistPanelItem(node.getJSONObject("playlistPanelVideoRenderer"), shelf)?.let {
                        out.add(it)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    extractTracksRecursive(node.opt(key), shelf, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractTracksRecursive(node.opt(i), shelf, out)
                }
            }
        }
    }

    private fun parseResponsiveItem(obj: JSONObject, shelf: String): Track? {
        val videoId = obj.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.length == 11 }
            ?: obj.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.length == 11 }
            ?: return null

        val flexColumns = obj.optJSONArray("flexColumns") ?: return null
        val title = extractRunsText(
            flexColumns.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        ).ifBlank { return null }

        val subtitle = extractRunsText(
            flexColumns.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        )
        val parts = subtitle.split("•").map { it.trim() }.filter { it.isNotBlank() }
        val artist = parts.firstOrNull { !it.equals("Song", true) && !it.equals("Video", true) }
            ?: "YouTube Music"
        val duration = parts.lastOrNull { it.contains(":") } ?: "3:30"

        val thumb = extractBestThumbnail(obj.optJSONObject("thumbnail"))
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            durationText = duration,
            thumbnailUrl = thumb,
            shelf = shelf
        )
    }

    private fun parseTwoRowItem(obj: JSONObject, shelf: String): Track? {
        val videoId = obj.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.length == 11 }
            ?: return null

        val title = extractRunsText(obj.optJSONObject("title")).ifBlank { return null }
        val subtitle = extractRunsText(obj.optJSONObject("subtitle"))
        val artist = subtitle.split("•").map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.equals("Song", true) }
            ?: "YouTube Music"

        val thumb = extractBestThumbnail(obj.optJSONObject("thumbnailRenderer"))
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            thumbnailUrl = thumb,
            shelf = shelf
        )
    }

    private fun parsePlaylistPanelItem(obj: JSONObject, shelf: String): Track? {
        val videoId = obj.optString("videoId").takeIf { it.length == 11 } ?: return null
        val title = extractRunsText(obj.optJSONObject("title")).ifBlank { return null }
        val artist = extractRunsText(obj.optJSONObject("shortBylineText"))
            .split("•").firstOrNull()?.trim().orEmpty().ifBlank { "YouTube Music" }
        val duration = extractRunsText(obj.optJSONObject("lengthText")).ifBlank { "3:30" }
        val thumb = extractBestThumbnail(obj.optJSONObject("thumbnail"))
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            durationText = duration,
            thumbnailUrl = thumb,
            shelf = shelf
        )
    }

    private fun extractRunsText(textObj: JSONObject?): String {
        if (textObj == null) return ""
        if (textObj.has("simpleText")) return textObj.optString("simpleText")
        val runs = textObj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractBestThumbnail(thumbContainer: JSONObject?): String? {
        if (thumbContainer == null) return null
        val thumbnails = thumbContainer.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: thumbContainer.optJSONArray("thumbnails")
            ?: return null
        if (thumbnails.length() == 0) return null
        val rawUrl = thumbnails.optJSONObject(thumbnails.length() - 1)?.optString("url").orEmpty()
        return rawUrl.replace(Regex("=w\\d+-h\\d+"), "=w544-h544").ifBlank { null }
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "3:30"
        val mins = seconds / 60
        val secs = seconds % 60
        return "%d:%02d".format(mins, secs)
    }
}
