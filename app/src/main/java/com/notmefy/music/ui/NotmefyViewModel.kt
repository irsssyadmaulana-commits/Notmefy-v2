package com.notmefy.music.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.notmefy.music.data.CookieVault
import com.notmefy.music.data.InnerTubeClient
import com.notmefy.music.data.LyricsEngine
import com.notmefy.music.model.EqualizerState
import com.notmefy.music.model.LyricLine
import com.notmefy.music.model.MusicShelf
import com.notmefy.music.model.Track
import com.notmefy.music.player.ActiveAudioFxController
import com.notmefy.music.player.ActiveStreamHeaders
import com.notmefy.music.player.NotmefyPlaybackService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

class NotmefyViewModel(application: Application) : AndroidViewModel(application) {

    val cookieVault = CookieVault(application)
    private val innerTube = InnerTubeClient(cookieVault)
    private val lyricsEngine = LyricsEngine()

    private var mediaController: MediaController? = null

    private val _shelves = MutableStateFlow<List<MusicShelf>>(emptyList())
    val shelves: StateFlow<List<MusicShelf>> = _shelves.asStateFlow()

    private val _isSyncing = MutableStateFlow(true)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncStatus = MutableStateFlow("Auto-syncing YouTube Music...")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(1L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _smartShuffle = MutableStateFlow(true)
    val smartShuffle: StateFlow<Boolean> = _smartShuffle.asStateFlow()

    private val _likedTracks = MutableStateFlow<List<Track>>(emptyList())
    val likedTracks: StateFlow<List<Track>> = _likedTracks.asStateFlow()

    private val _lyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyrics: StateFlow<List<LyricLine>> = _lyrics.asStateFlow()

    private val _bilingualEnabled = MutableStateFlow(true)
    val bilingualEnabled: StateFlow<Boolean> = _bilingualEnabled.asStateFlow()

    private val _eqState = MutableStateFlow(EqualizerState())
    val eqState: StateFlow<EqualizerState> = _eqState.asStateFlow()

    private val _cookieActive = MutableStateFlow(cookieVault.hasCookie())
    val cookieActive: StateFlow<Boolean> = _cookieActive.asStateFlow()

    init {
        connectMediaSession()
        autoRefreshCatalog()
        startProgressLoop()
        startAutoRadarPolling()
    }

    private fun connectMediaSession() {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                val token = SessionToken(
                    context,
                    ComponentName(context, NotmefyPlaybackService::class.java)
                )
                val controller = MediaController.Builder(context, token).buildAsync().await()
                mediaController = controller

                controller.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _isPlaying.value = isPlaying
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            playNext()
                        }
                    }
                })
            } catch (_: Exception) {
            }
        }
    }

    fun autoRefreshCatalog() {
        viewModelScope.launch {
            _isSyncing.value = true
            _syncStatus.value = if (cookieVault.hasCookie()) {
                "Syncing YT Music + Cookie Library..."
            } else {
                "Auto-fetching YT Music Charts & Quick Picks..."
            }

            val fetched = innerTube.fetchAutoHomeAndCharts()
            _shelves.value = fetched
            _isSyncing.value = false
            _syncStatus.value = if (fetched.isNotEmpty()) {
                "Live • ${fetched.sumOf { it.tracks.size }} YT Music tracks synced"
            } else {
                "Offline / Retrying auto-sync..."
            }
        }
    }

    private fun startAutoRadarPolling() {
        viewModelScope.launch {
            while (true) {
                delay(90_000L)
                if (!_isSyncing.value) {
                    val refreshed = innerTube.fetchAutoHomeAndCharts()
                    if (refreshed.isNotEmpty()) {
                        _shelves.value = refreshed
                    }
                }
            }
        }
    }

    private fun startProgressLoop() {
        viewModelScope.launch {
            while (true) {
                mediaController?.let { ctrl ->
                    _positionMs.value = ctrl.currentPosition.coerceAtLeast(0L)
                    _durationMs.value = ctrl.duration.coerceAtLeast(1L)
                }
                delay(400L)
            }
        }
    }

    fun search(query: String) {
        viewModelScope.launch {
            if (query.isBlank()) {
                _searchResults.value = emptyList()
                return@launch
            }
            _isSearching.value = true
            _searchResults.value = innerTube.searchSongs(query)
            _isSearching.value = false
        }
    }

    fun playTrack(track: Track, contextQueue: List<Track> = emptyList()) {
        viewModelScope.launch {
            _currentTrack.value = track
            _isResolvingStream.value = true

            // Zero-Repeat Fisher-Yates Smart Queue
            val baseList = if (contextQueue.isNotEmpty()) contextQueue else _queue.value
            val others = baseList.filter { it.videoId != track.videoId }.toMutableList()
            if (_smartShuffle.value) {
                others.shuffle()
            }
            _queue.value = listOf(track) + others

            // Load Synced Lyrics + Bilingual Translation automatically
            launch {
                val rawLyrics = lyricsEngine.fetchSyncedLyrics(track.title, track.artist)
                _lyrics.value = if (_bilingualEnabled.value && rawLyrics.isNotEmpty()) {
                    lyricsEngine.translateLyricsToIndonesian(rawLyrics)
                } else {
                    rawLyrics
                }
            }

            // Auto-populate Infinite Radio Queue if queue is short
            if (_queue.value.size < 4) {
                launch {
                    val radio = innerTube.fetchUpNextRadio(track.videoId)
                    if (radio.isNotEmpty()) {
                        _queue.value = (_queue.value + radio).distinctBy { it.videoId }
                    }
                }
            }

            // Resolve direct high-bitrate audio stream from YT Music
            val stream = innerTube.resolveAudioStream(track.videoId)
            _isResolvingStream.value = false

            if (stream != null) {
                val ctrl = mediaController ?: return@launch
                ActiveStreamHeaders.userAgent = stream.userAgent
                ActiveStreamHeaders.cookieHeader = stream.cookieHeader

                val mediaItem = MediaItem.Builder()
                    .setUri(Uri.parse(stream.audioUrl))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artist)
                            .setAlbumTitle(track.album)
                            .setArtworkUri(Uri.parse(track.thumbnailUrl))
                            .build()
                    )
                    .build()

                ctrl.setMediaItem(mediaItem)
                ctrl.prepare()
                ctrl.play()
            }
        }
    }

    fun togglePlayPause() {
        val ctrl = mediaController ?: return
        if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
    }

    fun playNext() {
        val list = _queue.value
        val current = _currentTrack.value ?: return
        val idx = list.indexOfFirst { it.videoId == current.videoId }
        if (idx >= 0 && idx + 1 < list.size) {
            playTrack(list[idx + 1], list)
        } else if (list.isNotEmpty()) {
            playTrack(list.first(), list)
        }
    }

    fun playPrevious() {
        val ctrl = mediaController
        if (ctrl != null && ctrl.currentPosition > 4000L) {
            ctrl.seekTo(0L)
            return
        }
        val list = _queue.value
        val current = _currentTrack.value ?: return
        val idx = list.indexOfFirst { it.videoId == current.videoId }
        if (idx > 0) {
            playTrack(list[idx - 1], list)
        }
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs)
    }

    fun toggleSmartShuffle() {
        _smartShuffle.value = !_smartShuffle.value
    }

    fun toggleLike(track: Track) {
        val current = _likedTracks.value.toMutableList()
        if (current.any { it.videoId == track.videoId }) {
            current.removeAll { it.videoId == track.videoId }
        } else {
            current.add(0, track)
        }
        _likedTracks.value = current
    }

    fun updateEqBand(bandIndex: Int, levelMb: Short) {
        val bands = _eqState.value.bandLevelsMb.toMutableList()
        if (bandIndex in bands.indices) {
            bands[bandIndex] = levelMb
            _eqState.value = _eqState.value.copy(bandLevelsMb = bands, presetName = "Custom")
            ActiveAudioFxController.onBandChanged?.invoke(bandIndex, levelMb)
        }
    }

    fun applyEqPreset(name: String, levels: List<Short>) {
        _eqState.value = _eqState.value.copy(presetName = name, bandLevelsMb = levels)
        levels.forEachIndexed { idx, mb ->
            ActiveAudioFxController.onBandChanged?.invoke(idx, mb)
        }
    }

    fun updateBassBoost(strength: Short) {
        _eqState.value = _eqState.value.copy(bassBoostStrength = strength)
        ActiveAudioFxController.onBassChanged?.invoke(strength)
    }

    fun saveYouTubeCookie(rawCookie: String) {
        cookieVault.saveCookie(rawCookie)
        _cookieActive.value = cookieVault.hasCookie()
        autoRefreshCatalog()
    }

    fun clearYouTubeCookie() {
        cookieVault.clearCookie()
        _cookieActive.value = false
        autoRefreshCatalog()
    }
}
