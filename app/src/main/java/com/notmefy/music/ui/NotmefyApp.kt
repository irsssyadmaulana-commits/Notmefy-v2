package com.notmefy.music.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.notmefy.music.model.Track

val NotmefyBg = Color(0xFF09090B)
val NotmefyCard = Color(0xFF141418)
val NotmefyGreen = Color(0xFF1ED760)
val NotmefyTextMuted = Color(0xFFA1A1AA)

@Composable
fun NotmefyApp(viewModel: NotmefyViewModel) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showFullPlayer by remember { mutableStateOf(false) }
    var showCookieWebView by remember { mutableStateOf(false) }

    val currentTrack by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isResolving by viewModel.isResolvingStream.collectAsState()

    if (showCookieWebView) {
        YouTubeCookieWebViewModal(
            onCookieCaptured = { cookie ->
                viewModel.saveYouTubeCookie(cookie)
                showCookieWebView = false
            },
            onClose = { showCookieWebView = false }
        )
        return
    }

    if (showFullPlayer && currentTrack != null) {
        FullPlayerScreen(
            viewModel = viewModel,
            onDismiss = { showFullPlayer = false }
        )
        return
    }

    Scaffold(
        containerColor = NotmefyBg,
        bottomBar = {
            Column {
                currentTrack?.let { track ->
                    MiniPlayerBar(
                        track = track,
                        isPlaying = isPlaying,
                        isLoading = isResolving,
                        onTogglePlay = { viewModel.togglePlayPause() },
                        onNext = { viewModel.playNext() },
                        onExpand = { showFullPlayer = true }
                    )
                }
                NavigationBar(containerColor = Color(0xFF0E0E12)) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                        label = { Text("Auto Home") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NotmefyGreen,
                            selectedTextColor = NotmefyGreen,
                            indicatorColor = NotmefyGreen.copy(alpha = 0.15f)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                        label = { Text("Search") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NotmefyGreen,
                            selectedTextColor = NotmefyGreen,
                            indicatorColor = NotmefyGreen.copy(alpha = 0.15f)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = "Studio & Cookie") },
                        label = { Text("Studio & Sync") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NotmefyGreen,
                            selectedTextColor = NotmefyGreen,
                            indicatorColor = NotmefyGreen.copy(alpha = 0.15f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (selectedTab) {
                0 -> AutoHomeScreen(viewModel)
                1 -> AutoSearchScreen(viewModel)
                2 -> StudioAndCookieScreen(
                    viewModel = viewModel,
                    onOpenWebLogin = { showCookieWebView = true }
                )
            }
        }
    }
}

@Composable
fun AutoHomeScreen(viewModel: NotmefyViewModel) {
    val shelves by viewModel.shelves.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val cookieActive by viewModel.cookieActive.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Notmefy",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = syncStatus,
                        color = if (cookieActive) NotmefyGreen else NotmefyTextMuted,
                        fontSize = 12.sp
                    )
                }
                FilledTonalButton(
                    onClick = { viewModel.autoRefreshCatalog() },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = NotmefyGreen.copy(alpha = 0.18f),
                        contentColor = NotmefyGreen
                    )
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sync", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncing) "Syncing..." else "Auto Sync")
                }
            }
        }

        if (isSyncing && shelves.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = NotmefyGreen)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Fetching live tracks from YouTube Music...",
                            color = NotmefyTextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        items(shelves) { shelf ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = shelf.title,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = shelf.subtitle,
                    color = NotmefyTextMuted,
                    fontSize = 12.sp
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shelf.tracks) { track ->
                        TrackCard(
                            track = track,
                            onClick = { viewModel.playTrack(track, shelf.tracks) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TrackCard(track: Track, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NotmefyCard)
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = NotmefyTextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AutoSearchScreen(viewModel: NotmefyViewModel) {
    var query by remember { mutableStateOf("") }
    val results by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()

    LaunchedEffect(query) {
        if (query.length >= 2) {
            kotlinx.coroutines.delay(450L)
            viewModel.search(query)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "Instant YT Music Search",
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Type song, artist, or mood (no URLs needed)...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(12.dp))

        if (isSearching) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = NotmefyGreen
            )
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NotmefyCard)
                        .clickable { viewModel.playTrack(track, results) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = track.thumbnailUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            track.title,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${track.artist} • ${track.durationText}",
                            color = NotmefyTextMuted,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = NotmefyGreen)
                }
            }
        }
    }
}

@Composable
fun StudioAndCookieScreen(
    viewModel: NotmefyViewModel,
    onOpenWebLogin: () -> Unit
) {
    val cookieActive by viewModel.cookieActive.collectAsState()
    val eqState by viewModel.eqState.collectAsState()
    var rawCookieInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                "YouTube Cookie & Auto-Sync",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = NotmefyCard),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (cookieActive) {
                            "Status: YouTube Cookie Connected (Liked Music & Personalized Feed Active)"
                        } else {
                            "Status: Guest Auto-Mode (Optional: Connect YT Cookie for Liked Songs)"
                        },
                        color = if (cookieActive) NotmefyGreen else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = onOpenWebLogin,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NotmefyGreen,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Login, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("One-Tap Login YouTube Music (Auto Capture Cookie)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = rawCookieInput,
                        onValueChange = { rawCookieInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Or paste raw YouTube Cookie header here...") },
                        maxLines = 2
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (rawCookieInput.isNotBlank()) {
                                    viewModel.saveYouTubeCookie(rawCookieInput)
                                    rawCookieInput = ""
                                }
                            }
                        ) {
                            Text("Save Cookie")
                        }
                        if (cookieActive) {
                            TextButton(onClick = { viewModel.clearYouTubeCookie() }) {
                                Text("Disconnect", color = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Hardware 5-Band Equalizer & Bass Boost",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = NotmefyCard),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val presets = mapOf(
                            "Flat" to listOf<Short>(0, 0, 0, 0, 0),
                            "Bass" to listOf<Short>(600, 400, 0, 100, 200),
                            "Vocal" to listOf<Short>(-200, 100, 500, 400, 100),
                            "Club" to listOf<Short>(500, 300, -100, 300, 500)
                        )
                        presets.forEach { (name, levels) ->
                            FilterChip(
                                selected = eqState.presetName == name,
                                onClick = { viewModel.applyEqPreset(name, levels) },
                                label = { Text(name) }
                            )
                        }
                    }

                    val labels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
                    eqState.bandLevelsMb.forEachIndexed { idx, level ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(labels[idx], color = NotmefyTextMuted, modifier = Modifier.width(56.dp), fontSize = 12.sp)
                            Slider(
                                value = level.toFloat(),
                                onValueChange = { viewModel.updateEqBand(idx, it.toInt().toShort()) },
                                valueRange = -1000f..1000f,
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(thumbColor = NotmefyGreen, activeTrackColor = NotmefyGreen)
                            )
                        }
                    }

                    Text("Bass Boost: ${eqState.bassBoostStrength / 10}%", color = Color.White, fontSize = 13.sp)
                    Slider(
                        value = eqState.bassBoostStrength.toFloat(),
                        onValueChange = { viewModel.updateBassBoost(it.toInt().toShort()) },
                        valueRange = 0f..1000f,
                        colors = SliderDefaults.colors(thumbColor = NotmefyGreen, activeTrackColor = NotmefyGreen)
                    )
                }
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF18181F))
            .clickable { onExpand() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (isLoading) "Extracting YT Music audio stream..." else track.artist,
                color = if (isLoading) NotmefyGreen else NotmefyTextMuted,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
        IconButton(onClick = onTogglePlay) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play/Pause",
                tint = Color.White
            )
        }
        IconButton(onClick = onNext) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
        }
    }
}

@Composable
fun FullPlayerScreen(viewModel: NotmefyViewModel, onDismiss: () -> Unit) {
    val track by viewModel.currentTrack.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()
    val lyrics by viewModel.lyrics.collectAsState()
    val shuffle by viewModel.smartShuffle.collectAsState()
    val likedTracks by viewModel.likedTracks.collectAsState()

    val current = track ?: return
    val isLiked = likedTracks.any { it.videoId == current.videoId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1A2E22), NotmefyBg)))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = Color.White)
            }
            Text("NOW PLAYING • YT MUSIC FREE", color = NotmefyGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = { viewModel.toggleLike(current) }) {
                Icon(
                    if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Like",
                    tint = if (isLiked) NotmefyGreen else Color.White
                )
            }
        }

        AsyncImage(
            model = current.thumbnailUrl,
            contentDescription = current.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(210.dp).clip(RoundedCornerShape(18.dp))
        )
        Spacer(Modifier.height(14.dp))
        Text(current.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(current.artist, color = NotmefyTextMuted, fontSize = 14.sp)

        Slider(
            value = pos.toFloat().coerceIn(0f, dur.toFloat()),
            onValueChange = { viewModel.seekTo(it.toLong()) },
            valueRange = 0f..dur.toFloat(),
            colors = SliderDefaults.colors(thumbColor = NotmefyGreen, activeTrackColor = NotmefyGreen)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.toggleSmartShuffle() }) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = "Fisher-Yates Shuffle",
                    tint = if (shuffle) NotmefyGreen else NotmefyTextMuted
                )
            }
            IconButton(onClick = { viewModel.playPrevious() }) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(
                onClick = { viewModel.togglePlayPause() },
                modifier = Modifier.size(62.dp).background(NotmefyGreen, CircleShape)
            ) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.Black,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = { viewModel.playNext() }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = { viewModel.autoRefreshCatalog() }) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Auto Radio", tint = NotmefyGreen)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Synced Bilingual Lyrics (Tap line to seek)", color = NotmefyGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            if (lyrics.isEmpty()) {
                item {
                    Text("No synced lyrics found for this track.", color = NotmefyTextMuted, fontSize = 13.sp)
                }
            } else {
                items(lyrics) { line ->
                    val isActive = pos >= line.timeMs && pos < line.timeMs + 4500L
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.seekTo(line.timeMs) }
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = line.originalText,
                            color = if (isActive) NotmefyGreen else Color.White,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 15.sp
                        )
                        line.translatedText?.let { tr ->
                            if (tr != line.originalText) {
                                Text(tr, color = NotmefyTextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeCookieWebViewModal(
    onCookieCaptured: (String) -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(NotmefyBg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Login YT Music -> Tap Capture", color = Color.White, fontWeight = FontWeight.Bold)
            Row {
                Button(
                    onClick = {
                        val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                        if (cookie.isNotBlank()) {
                            onCookieCaptured(cookie)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NotmefyGreen, contentColor = Color.Black)
                ) {
                    Text("Capture Cookie", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptCookie(true)
                    webViewClient = WebViewClient()
                    loadUrl("https://music.youtube.com")
                }
            }
        )
    }
}
