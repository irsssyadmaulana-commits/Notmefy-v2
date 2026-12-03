package com.notmefy.music.model

data class Track(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "YouTube Music",
    val durationText: String = "3:30",
    val thumbnailUrl: String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
    val shelf: String = "Auto Radar"
)

data class MusicShelf(
    val title: String,
    val subtitle: String,
    val tracks: List<Track>
)

data class StreamInfo(
    val videoId: String,
    val audioUrl: String,
    val bitrateKbps: Int,
    val mimeType: String,
    val userAgent: String,
    val cookieHeader: String?
)

data class LyricLine(
    val timeMs: Long,
    val originalText: String,
    val translatedText: String? = null
)

data class EqualizerState(
    val enabled: Boolean = true,
    val presetName: String = "Flat",
    val bandLevelsMb: List<Short> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Short = 250
)
