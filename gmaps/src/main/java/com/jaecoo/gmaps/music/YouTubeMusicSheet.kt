package com.jaecoo.gmaps.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jaecoo.gmaps.QrCodeHelper
import kotlinx.coroutines.launch

/**
 * Compact music bar docked below Google Maps so the user can view Maps
 * and control YouTube Music on the same screen.
 */
@Composable
fun DockedMusicBar(
    musicState: MusicPlayerState,
    onPrev: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenMusicSheet: () -> Unit,
    onTogglePopup: () -> Unit,
    onStop: () -> Unit
) {
    val track = musicState.currentTrack ?: return

    val barBg = Color(0xFF0F172A)
    val cyan = Color(0xFF22D3EE)
    val mint = Color(0xFF10B981)
    val violet = Color(0xFF8B5CF6)
    val rose = Color(0xFFF43F5E)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(barBg)
            .border(1.dp, Color(0xFF1E293B))
    ) {
        val progress = if (musicState.durationMs > 0L) {
            (musicState.positionMs.toFloat() / musicState.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        if (musicState.isResolvingStream || musicState.isBuffering) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = cyan,
                trackColor = Color(0xFF1E293B)
            )
        } else {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = mint,
                trackColor = Color(0xFF1E293B)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1E293B))
                    .clickable { onOpenMusicSheet() }
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onOpenMusicSheet() }
            ) {
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = musicState.errorMessage ?: track.artist,
                    color = if (musicState.errorMessage != null) rose else Color(0xFF94A3B8),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onPrev,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E293B))
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White)
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(mint)
            ) {
                if (musicState.isResolvingStream) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color(0xFF032016),
                        strokeWidth = 2.2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play or Pause",
                        tint = Color(0xFF032016),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E293B))
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
            }

            FilledTonalButton(
                onClick = onTogglePopup,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (musicState.isPopupActive) cyan.copy(alpha = 0.28f) else violet.copy(alpha = 0.25f),
                    contentColor = if (musicState.isPopupActive) cyan else Color(0xFFD8B4FE)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (musicState.isPopupActive) "ซ่อน Popup" else "Popup",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }

            IconButton(
                onClick = onStop,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(rose.copy(alpha = 0.18f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close Music", tint = rose, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Overlay drawer/sheet for browsing YouTube Music, TV Code Login, Search, and Queue
 * while Google Maps remains loaded underneath.
 */
@Composable
fun YouTubeMusicSheet(
    authManager: SmartTubeAuthManager,
    musicRepository: YouTubeMusicRepository,
    musicPlayer: MusicPlayerManager,
    onStartTvLogin: () -> Unit,
    onTogglePopup: () -> Unit,
    onClose: () -> Unit
) {
    val authState by authManager.accountState.collectAsState()
    val playerState by musicPlayer.state.collectAsState()
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(MusicFeedTab.HOME) }
    var selectedGenreQuery by remember { mutableStateOf<String?>(null) }
    var searchInput by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<MusicTrackItem>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<MusicPlaylistItem>>(emptyList()) }
    var openedPlaylist by remember { mutableStateOf<MusicPlaylistItem?>(null) }
    var openedPlaylistTracks by remember { mutableStateOf<List<MusicTrackItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val bg = Color(0xF5090E1A)
    val card = Color(0xFF111827)
    val card2 = Color(0xFF172033)
    val cyan = Color(0xFF22D3EE)
    val mint = Color(0xFF10B981)
    val violet = Color(0xFF8B5CF6)
    val amber = Color(0xFFF59E0B)
    val rose = Color(0xFFF43F5E)

    val genreChips = remember {
        listOf(
            "ทั้งหมด" to null,
            "🔥 ฮิตไทย" to "เพลงฮิตไทย 2026",
            "🚗 ขับรถชิล" to "เพลงฟังสบาย ขับรถ",
            "🎤 ลูกทุ่ง" to "เพลงลูกทุ่ง ยอดนิยม",
            "🎸 Rock" to "เพลงร็อกไทย ยอดนิยม",
            "🎧 Lo-Fi" to "Lo-Fi chill beats 24h",
            "⚡ EDM" to "EDM Dance Remix"
        )
    }

    fun openPlaylist(pl: MusicPlaylistItem, autoPlayAll: Boolean) {
        scope.launch {
            isLoading = true
            errorMsg = null
            musicRepository.loadPlaylistTracks(pl.url).onSuccess { (meta, list) ->
                val resolvedMeta = meta?.let {
                    if (it.title == "เพลย์ลิสต์" && pl.title.isNotBlank()) it.copy(title = pl.title, author = pl.author) else it
                } ?: pl
                if (autoPlayAll && list.isNotEmpty()) {
                    musicPlayer.playPlaylist(list, 0)
                } else {
                    openedPlaylist = resolvedMeta
                    openedPlaylistTracks = list
                }
            }.onFailure { err ->
                errorMsg = err.message ?: "โหลดเพลย์ลิสต์ไม่สำเร็จ"
            }
            isLoading = false
        }
    }

    fun loadActiveTab() {
        if (activeTab == MusicFeedTab.QUEUE) {
            tracks = playerState.queue
            isLoading = false
            errorMsg = null
            return
        }
        if (activeTab == MusicFeedTab.SEARCH && searchInput.isBlank()) {
            tracks = emptyList()
            isLoading = false
            errorMsg = null
            return
        }
        scope.launch {
            isLoading = true
            errorMsg = null
            when (activeTab) {
                MusicFeedTab.HOME -> {
                    musicRepository.loadHomeMusic(selectedGenreQuery).onSuccess { tracks = it }
                        .onFailure { errorMsg = it.message ?: "โหลดรายการเพลงไม่สำเร็จ" }
                }
                MusicFeedTab.PLAYLISTS -> {
                    openedPlaylist = null
                    openedPlaylistTracks = emptyList()
                    musicRepository.loadPlaylists(searchInput.takeIf { it.isNotBlank() })
                        .onSuccess { playlists = it }
                        .onFailure { errorMsg = it.message ?: "โหลดเพลย์ลิสต์ไม่สำเร็จ" }
                }
                MusicFeedTab.LIBRARY -> {
                    musicRepository.loadLibraryMusic().onSuccess { tracks = it }
                        .onFailure { errorMsg = it.message ?: "โหลดรายการเพลงไม่สำเร็จ" }
                }
                MusicFeedTab.SEARCH -> {
                    musicRepository.searchMusic(searchInput).onSuccess { tracks = it }
                        .onFailure { errorMsg = it.message ?: "ค้นหาเพลงไม่สำเร็จ" }
                }
                MusicFeedTab.QUEUE -> {
                    tracks = playerState.queue
                }
            }
            isLoading = false
        }
    }

    LaunchedEffect(activeTab, selectedGenreQuery, authState.isLoggedIn) {
        if (activeTab != MusicFeedTab.QUEUE) {
            loadActiveTab()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = mint, modifier = Modifier.size(24.dp))
                Text(
                    text = "YouTube Music (ไม่มีโฆษณา)",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )

                FilledTonalButton(
                    onClick = onTogglePopup,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = violet.copy(alpha = 0.25f),
                        contentColor = Color(0xFFD8B4FE)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (playerState.isPopupActive) "ซ่อน Popup" else "เปิด Popup ลอย",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }

                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("กลับไปดู Maps", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            // SmartTube TV Code Login Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(card)
                    .border(1.dp, Color(0xFF24324A), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = if (authState.isLoggedIn) mint else amber)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (authState.isLoggedIn) {
                                "บัญชี: ${authState.accountName ?: "เข้าสู่ระบบแล้ว"}"
                            } else {
                                "เข้าสู่ระบบ YouTube Music ด้วยรหัส TV Code (google.com/device)"
                            },
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                authState.isLoggedIn -> authState.accountEmail ?: "พร้อมดึงประวัติและช่องที่ติดตาม"
                                authState.authError != null -> "⚠ ${authState.authError}"
                                else -> "สแกน QR หรือเปิด google.com/device บนมือถือเพื่อยืนยันได้ทันที"
                            },
                            color = if (authState.authError != null) rose else Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        )
                    }

                    if (authState.isLoggedIn) {
                        OutlinedButton(onClick = { authManager.signOut() }) {
                            Text("ออกจากระบบ", color = rose, fontSize = 12.sp)
                        }
                    } else if (authState.isPollingLogin || authState.isStartingLogin) {
                        OutlinedButton(onClick = { authManager.cancelLogin() }) {
                            Text("ยกเลิก", color = amber, fontSize = 12.sp)
                        }
                    } else {
                        Button(
                            onClick = onStartTvLogin,
                            colors = ButtonDefaults.buttonColors(containerColor = amber, contentColor = Color(0xFF1F1400))
                        ) {
                            Text("🔑 Login ด้วย TV Code", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }

                val code = authState.userCode
                val verifyUrl = authState.verificationUrl
                if ((authState.isPollingLogin || authState.isStartingLogin) && !code.isNullOrBlank()) {
                    val qrBmp = remember(verifyUrl) {
                        verifyUrl?.let { QrCodeHelper.generateQrBitmap(it, 360)?.asImageBitmap() }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(card2)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (qrBmp != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .padding(6.dp)
                            ) {
                                Image(bitmap = qrBmp, contentDescription = "QR TV Code", modifier = Modifier.size(104.dp))
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("1. สแกน QR ด้วยมือถือ หรือเข้าเว็บ google.com/device", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                            Text("2. ใส่รหัสยืนยันด้านล่าง (หรือกดยืนยันในหน้ารีโมตมือถือ):", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                            Text(
                                text = code,
                                color = cyan,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 3.sp
                            )
                        }
                    }
                }
            }

            // Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MusicFeedTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val label = if (tab == MusicFeedTab.QUEUE) "${tab.label} (${playerState.queue.size})" else tab.label
                    FilledTonalButton(
                        onClick = { activeTab = tab },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (selected) mint.copy(alpha = 0.25f) else card2,
                            contentColor = if (selected) mint else Color(0xFFCBD5E1)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(label, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                    }
                }
            }

            // Search bar (searches songs/links in Search, or playlists in Playlists)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = {
                        Text(
                            if (activeTab == MusicFeedTab.PLAYLISTS) {
                                "ค้นหาเพลย์ลิสต์ หรือวางลิงก์ playlist?list=..."
                            } else {
                                "ค้นหาชื่อเพลง, ศิลปิน หรือวางลิงก์ YouTube / YT Music"
                            },
                            fontSize = 13.sp
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cyan,
                        unfocusedBorderColor = Color(0xFF24324A),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (activeTab != MusicFeedTab.PLAYLISTS) {
                            activeTab = MusicFeedTab.SEARCH
                        }
                        loadActiveTab()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016))
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ค้นหา", fontWeight = FontWeight.Bold)
                }
            }

            if (activeTab == MusicFeedTab.HOME) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    genreChips.forEach { (title, query) ->
                        val active = selectedGenreQuery == query
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) cyan.copy(alpha = 0.22f) else card2)
                                .border(1.dp, if (active) cyan else Color(0xFF24324A), RoundedCornerShape(999.dp))
                                .clickable { selectedGenreQuery = query }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(title, color = if (active) cyan else Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Track or Playlist List
            val shownTracks = when (activeTab) {
                MusicFeedTab.QUEUE -> playerState.queue
                MusicFeedTab.PLAYLISTS -> openedPlaylistTracks
                else -> tracks
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = cyan)
                        }
                    }
                    errorMsg != null -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(errorMsg.orEmpty(), color = rose, fontSize = 14.sp)
                        }
                    }
                    activeTab == MusicFeedTab.PLAYLISTS && openedPlaylist == null -> {
                        if (playlists.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("ไม่พบเพลย์ลิสต์ ลองค้นหาหรือวางลิงก์ playlist?list=... ด้านบน", color = Color(0xFF94A3B8), fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(playlists, key = { it.playlistId }) { pl ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(card)
                                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                                            .clickable { openPlaylist(pl, autoPlayAll = false) }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AsyncImage(
                                            model = pl.thumbnailUrl,
                                            contentDescription = pl.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(58.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(card2)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.title,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = listOf(pl.author, pl.trackCountText).filter { it.isNotBlank() }.joinToString(" • "),
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Button(
                                            onClick = { openPlaylist(pl, autoPlayAll = true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016)),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("เล่นทั้งหมด", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    shownTracks.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (activeTab == MusicFeedTab.SEARCH) "พิมพ์ชื่อเพลงหรือวางลิงก์เพลย์ลิสต์แล้วกดค้นหาได้เลย" else "ยังไม่มีรายการเพลง",
                                color = Color(0xFF94A3B8),
                                fontSize = 14.sp
                            )
                        }
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            openedPlaylist?.takeIf { activeTab == MusicFeedTab.PLAYLISTS }?.let { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(card2)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            openedPlaylist = null
                                            openedPlaylistTracks = emptyList()
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp), tint = cyan)
                                        Spacer(Modifier.width(4.dp))
                                        Text("กลับ", color = cyan, fontSize = 12.sp)
                                    }
                                    Icon(Icons.Default.QueueMusic, contentDescription = null, tint = mint, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "${pl.title} (${shownTracks.size} เพลง)",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { musicPlayer.playPlaylist(shownTracks, 0) },
                                        colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("เล่นทั้งหมด", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(shownTracks, key = { it.url }) { item ->
                                    val isCurrent = playerState.currentTrack?.url == item.url
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isCurrent) mint.copy(alpha = 0.14f) else card)
                                            .border(
                                                1.dp,
                                                if (isCurrent) mint.copy(alpha = 0.6f) else Color(0xFF1E293B),
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                musicPlayer.playTrack(item, shownTracks)
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AsyncImage(
                                            model = item.thumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(card2)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                color = if (isCurrent) mint else Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = listOf(item.artist, item.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (activeTab != MusicFeedTab.QUEUE) {
                                            OutlinedButton(
                                                onClick = { musicPlayer.enqueueTrack(item) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, tint = cyan, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(3.dp))
                                                Text("คิว", color = cyan, fontSize = 11.5.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
