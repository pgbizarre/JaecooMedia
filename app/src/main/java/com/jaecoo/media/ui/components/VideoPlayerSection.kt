package com.jaecoo.media.ui.components

import android.app.Activity
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.jaecoo.media.R
import kotlin.math.roundToInt
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.data.OfflineDownloadProgress
import com.jaecoo.media.data.PlayerDisplayMode
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.player.PlayerUiState
import com.jaecoo.media.player.YouTubeRepeatMode
import com.jaecoo.media.ui.theme.AccentBlue
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary
import com.jaecoo.media.ui.theme.YouTubeRed

private val PlaybackSpeeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@Composable
fun VideoPlayerSection(
    player: ExoPlayer,
    playerState: PlayerUiState,
    displayMode: PlayerDisplayMode = PlayerDisplayMode.NORMAL,
    onChangeDisplayMode: (PlayerDisplayMode) -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onStop: () -> Unit,
    onOpenPopup: () -> Unit,
    onReturnFromPopup: () -> Unit,
    onSelectQuality: (Int) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    isOfflineDownloaded: Boolean = false,
    offlineDownloadProgress: OfflineDownloadProgress? = null,
    onDownloadOffline: () -> Unit = {},
    onCancelOfflineDownload: (String) -> Unit = {},
    onCycleRepeatMode: () -> Unit = {}
) {
    val activeMedia = playerState.activeMedia ?: return
    var isFullscreen by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    if (isFullscreen && !playerState.isPopupActive) {
        FullscreenPlayerDialog(
            player = player,
            playerState = playerState,
            title = activeMedia.title,
            onTogglePlayPause = onTogglePlayPause,
            onSeekRelative = onSeekRelative,
            onSelectSpeed = onSelectSpeed,
            onSelectQuality = onSelectQuality,
            onSelectAudioTrack = onSelectAudioTrack,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onOpenPopup = {
                isFullscreen = false
                onOpenPopup()
            },
            onDismiss = { isFullscreen = false }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceDark
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (activeMedia is ActiveMedia.Radio && !playerState.isPopupActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E2A1B)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color(0xFF22C55E),
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Radio,
                                contentDescription = null,
                                tint = Color(0xFF22C55E),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeMedia.title,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playerState.errorMessage ?: activeMedia.subtitle,
                            color = if (playerState.errorMessage != null) YouTubeRed else Color(0xFF22C55E),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.height(42.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "เล่น/หยุด",
                            tint = Color(0xFF031525)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = onStop,
                        modifier = Modifier.height(42.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "ปิด", tint = YouTubeRed)
                    }
                }
            } else if (playerState.isPopupActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("กำลังเล่นในหน้าต่างลอย (Popup)", "Playing in floating window (Popup)"),
                            color = AccentCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = activeMedia.title,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onReturnFromPopup,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(tr("ดึงกลับ", "Restore"), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onStop,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "ปิด", tint = YouTubeRed)
                    }
                }
            } else if (displayMode == PlayerDisplayMode.MINI) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(208.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        var miniSeekFeedback by remember { mutableStateOf<Pair<Long, Long>?>(null) }
                        LaunchedEffect(miniSeekFeedback) {
                            if (miniSeekFeedback != null) {
                                delay(850L)
                                miniSeekFeedback = null
                            }
                        }

                        if (!isFullscreen) {
                            ExoPlayerSurface(
                                player = player,
                                canDoubleTapSeek = activeMedia is ActiveMedia.YouTube,
                                onDoubleTapSeek = { delta ->
                                    onSeekRelative(delta)
                                    miniSeekFeedback = delta to System.currentTimeMillis()
                                },
                                largeCenterControls = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        miniSeekFeedback?.let { (delta, _) ->
                            val isRewind = delta < 0
                            Box(
                                modifier = Modifier
                                    .align(if (isRewind) Alignment.CenterStart else Alignment.CenterEnd)
                                    .padding(horizontal = 8.dp)
                                    .background(Color(0xCC000000), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isRewind) tr("⏪ -10 วิ", "⏪ -10s") else tr("+10 วิ ⏩", "+10s ⏩"),
                                    color = AccentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (playerState.isBuffering) {
                            CircularProgressIndicator(
                                color = AccentCyan,
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column {
                            Text(
                                text = activeMedia.title,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activeMedia.subtitle} • " + tr("โหมดย่อจอ", "Mini mode"),
                                color = AccentCyan,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (activeMedia is ActiveMedia.YouTube) {
                                Button(
                                    onClick = { onSeekRelative(-10_000L) },
                                    modifier = Modifier.height(40.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.Replay10, contentDescription = "ถอย 10 วิ", tint = TextPrimary)
                                }
                            }

                            Button(
                                onClick = onTogglePlayPause,
                                modifier = Modifier.height(40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "เล่น/หยุด",
                                    tint = TextPrimary
                                )
                            }

                            if (activeMedia is ActiveMedia.YouTube) {
                                Button(
                                    onClick = { onSeekRelative(10_000L) },
                                    modifier = Modifier.height(40.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.Forward10, contentDescription = "ข้าม 10 วิ", tint = TextPrimary)
                                }
                            }

                            Button(
                                onClick = { onChangeDisplayMode(PlayerDisplayMode.NORMAL) },
                                modifier = Modifier.height(40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInFull,
                                    contentDescription = "จอปกติ",
                                    tint = AccentCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("จอปกติ", "Normal"), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }

                            Button(
                                onClick = onOpenPopup,
                                modifier = Modifier.height(40.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentCyan,
                                    contentColor = Color(0xFF031525)
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureInPictureAlt,
                                    contentDescription = "Popup ลอย",
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Button(
                                onClick = onStop,
                                modifier = Modifier.height(40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B1518)),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "หยุดเล่น",
                                    tint = YouTubeRed
                                )
                            }
                        }
                    }
                }
            } else {
                // Video Surface
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    var seekFeedback by remember { mutableStateOf<Pair<Long, Long>?>(null) }
                    LaunchedEffect(seekFeedback) {
                        if (seekFeedback != null) {
                            delay(850L)
                            seekFeedback = null
                        }
                    }

                    if (!isFullscreen) {
                        ExoPlayerSurface(
                            player = player,
                            canDoubleTapSeek = activeMedia is ActiveMedia.YouTube,
                            onDoubleTapSeek = { delta ->
                                onSeekRelative(delta)
                                seekFeedback = delta to System.currentTimeMillis()
                            },
                            canSkipPrevious = activeMedia is ActiveMedia.YouTube,
                            canSkipNext = activeMedia is ActiveMedia.YouTube,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    seekFeedback?.let { (delta, _) ->
                        val isRewind = delta < 0
                        Box(
                            modifier = Modifier
                                .align(if (isRewind) Alignment.CenterStart else Alignment.CenterEnd)
                                .padding(horizontal = 24.dp)
                                .background(Color(0xBB000000), RoundedCornerShape(14.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (isRewind) tr("⏪ -10 วิ", "⏪ -10s") else tr("+10 วิ ⏩", "+10s ⏩"),
                                color = AccentCyan,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            color = AccentCyan,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    playerState.errorMessage?.let { err ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xCC000000))
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = err,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Title & SmartTube-style Big Touch Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = activeMedia.title,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeMedia.subtitle,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Primary Row: -10s, Play/Pause, +10s, Popup, Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeMedia is ActiveMedia.YouTube) {
                            Button(
                                onClick = { onSeekRelative(-10_000L) },
                                modifier = Modifier.height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(Icons.Default.Replay10, contentDescription = "ถอย 10 วิ", tint = TextPrimary)
                            }
                        }

                        Button(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.height(46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "เล่น/หยุด",
                                tint = TextPrimary
                            )
                        }

                        if (activeMedia is ActiveMedia.YouTube) {
                            Button(
                                onClick = { onSeekRelative(10_000L) },
                                modifier = Modifier.height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(Icons.Default.Forward10, contentDescription = "ข้าม 10 วิ", tint = TextPrimary)
                            }
                        }

                        Button(
                            onClick = onOpenPopup,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color(0xFF031525)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureInPictureAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Popup ลอย",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = onStop,
                            modifier = Modifier.height(46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B1518)),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "หยุดเล่น",
                                tint = YouTubeRed
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Secondary SmartTube Row: Speed, Quality, Fullscreen
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeMedia is ActiveMedia.YouTube) {
                            Box {
                                Button(
                                    onClick = { showSpeedMenu = true },
                                    modifier = Modifier.height(42.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = "ความเร็ว",
                                        tint = AccentCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${playerState.playbackSpeed}x",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false }
                                ) {
                                    PlaybackSpeeds.forEach { speed ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${speed}x",
                                                    fontWeight = if (speed == playerState.playbackSpeed) {
                                                        FontWeight.Bold
                                                    } else {
                                                        FontWeight.Normal
                                                    }
                                                )
                                            },
                                            onClick = {
                                                showSpeedMenu = false
                                                onSelectSpeed(speed)
                                            }
                                        )
                                    }
                                }
                            }

                            val repeatMode = playerState.youtubeRepeatMode
                            val repeatActive = repeatMode != YouTubeRepeatMode.OFF
                            val repeatColor = when (repeatMode) {
                                YouTubeRepeatMode.REPEAT_ALL -> AccentCyan
                                YouTubeRepeatMode.REPEAT_ONE -> FavoriteGold
                                YouTubeRepeatMode.OFF -> TextSecondary
                            }
                            Button(
                                onClick = onCycleRepeatMode,
                                modifier = Modifier.height(42.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (repeatActive) Color(0xFF102A3D) else SurfaceElevated
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = if (repeatMode == YouTubeRepeatMode.REPEAT_ONE) {
                                        Icons.Default.RepeatOne
                                    } else {
                                        Icons.Default.Repeat
                                    },
                                    contentDescription = "เล่นวนซ้ำ",
                                    tint = repeatColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = when (repeatMode) {
                                        YouTubeRepeatMode.OFF -> tr("วนซ้ำ: ปิด", "Repeat: Off")
                                        YouTubeRepeatMode.REPEAT_ALL -> tr("วนซ้ำรายการ", "Repeat All")
                                        YouTubeRepeatMode.REPEAT_ONE -> tr("วนซ้ำคลิปนี้", "Repeat One")
                                    },
                                    color = if (repeatActive) repeatColor else TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (repeatActive) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }

                            if (activeMedia.options.size > 1) {
                                Box {
                                    Button(
                                        onClick = { showQualityMenu = true },
                                        modifier = Modifier.height(42.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                        contentPadding = PaddingValues(horizontal = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tune,
                                            contentDescription = "ความชัด",
                                            tint = AccentCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = activeMedia.options.getOrNull(activeMedia.selectedIndex)?.label ?: "Auto",
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showQualityMenu,
                                        onDismissRequest = { showQualityMenu = false }
                                    ) {
                                        activeMedia.options.forEachIndexed { idx, opt ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = opt.label,
                                                        fontWeight = if (idx == activeMedia.selectedIndex) {
                                                            FontWeight.Bold
                                                        } else {
                                                            FontWeight.Normal
                                                        }
                                                    )
                                                },
                                                onClick = {
                                                    showQualityMenu = false
                                                    onSelectQuality(idx)
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (activeMedia.audioTracks.isNotEmpty()) {
                                val currentAudioLabel = activeMedia.audioTracks
                                    .getOrNull(activeMedia.selectedAudioIndex)?.label ?: "เสียงหลัก"
                                Box {
                                    Button(
                                        onClick = { if (activeMedia.audioTracks.size > 1) showAudioMenu = true },
                                        modifier = Modifier.height(42.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                        contentPadding = PaddingValues(horizontal = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = "ภาษาเสียง",
                                            tint = if (activeMedia.audioTracks.size > 1) AccentCyan else TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = currentAudioLabel,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showAudioMenu,
                                        onDismissRequest = { showAudioMenu = false }
                                    ) {
                                        activeMedia.audioTracks.forEachIndexed { idx, track ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = track.label,
                                                        fontWeight = if (idx == activeMedia.selectedAudioIndex) {
                                                            FontWeight.Bold
                                                        } else {
                                                            FontWeight.Normal
                                                        }
                                                    )
                                                },
                                                onClick = {
                                                    showAudioMenu = false
                                                    onSelectAudioTrack(idx)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (activeMedia is ActiveMedia.YouTube && !activeMedia.video.isLive) {
                            when {
                                offlineDownloadProgress != null -> {
                                    Button(
                                        onClick = { onCancelOfflineDownload(offlineDownloadProgress.videoId) },
                                        modifier = Modifier.height(42.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF102A3D)),
                                        contentPadding = PaddingValues(horizontal = 10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = AccentCyan,
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${offlineDownloadProgress.progressPercent}%",
                                            color = AccentCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                isOfflineDownloaded || activeMedia.isOffline -> {
                                    Surface(
                                        modifier = Modifier
                                            .height(42.dp)
                                            .border(1.dp, Color(0xFF22C55E), RoundedCornerShape(21.dp)),
                                        shape = RoundedCornerShape(21.dp),
                                        color = Color(0xFF0E2A1B)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CloudDone,
                                                contentDescription = null,
                                                tint = Color(0xFF22C55E),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Offline",
                                                color = Color(0xFF22C55E),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = onDownloadOffline,
                                        modifier = Modifier.height(42.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                                        contentPadding = PaddingValues(horizontal = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = tr("โหลดดู Offline", "Save Offline"),
                                            tint = AccentCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = tr("โหลด Offline", "Offline"),
                                            color = AccentCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = { onChangeDisplayMode(PlayerDisplayMode.MINI) },
                            modifier = Modifier.height(42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloseFullscreen,
                                contentDescription = "ย่อจอ",
                                tint = AccentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("ย่อจอ", "Mini"), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = { isFullscreen = true },
                            modifier = Modifier.height(42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = tr("เต็มจอ", "Fullscreen"),
                                tint = TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("เต็มจอ", "Fullscreen"), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun ExoPlayerSurface(
    player: ExoPlayer,
    canDoubleTapSeek: Boolean = false,
    onDoubleTapSeek: (Long) -> Unit = {},
    canSkipPrevious: Boolean = false,
    canSkipNext: Boolean = false,
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    largeCenterControls: Boolean = true,
    modifier: Modifier = Modifier
) {
    val currentCanDoubleTap = androidx.compose.runtime.rememberUpdatedState(canDoubleTapSeek)
    val currentOnSeek = androidx.compose.runtime.rememberUpdatedState(onDoubleTapSeek)
    val currentCanPrev = androidx.compose.runtime.rememberUpdatedState(canSkipPrevious)
    val currentCanNext = androidx.compose.runtime.rememberUpdatedState(canSkipNext)
    val currentOnPrev = androidx.compose.runtime.rememberUpdatedState(onSkipPrevious)
    val currentOnNext = androidx.compose.runtime.rememberUpdatedState(onSkipNext)

    val wrappedPlayer = remember(player) {
        object : ForwardingPlayer(player) {
            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> currentCanPrev.value
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> currentCanNext.value
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun getAvailableCommands(): Player.Commands {
                val builder = super.getAvailableCommands().buildUpon()
                if (currentCanPrev.value) {
                    builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                } else {
                    builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS)
                    builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                }
                if (currentCanNext.value) {
                    builder.add(Player.COMMAND_SEEK_TO_NEXT)
                    builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                } else {
                    builder.remove(Player.COMMAND_SEEK_TO_NEXT)
                    builder.remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                }
                return builder.build()
            }

            override fun seekToPrevious() {
                if (currentCanPrev.value) {
                    currentOnPrev.value()
                } else {
                    super.seekToPrevious()
                }
            }

            override fun seekToPreviousMediaItem() {
                seekToPrevious()
            }

            override fun seekToNext() {
                if (currentCanNext.value) {
                    currentOnNext.value()
                } else {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                seekToNext()
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                useController = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShowRewindButton(false)
                setShowFastForwardButton(false)
                setShowPreviousButton(true)
                setShowNextButton(true)
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                this.player = wrappedPlayer

                // Swap small Media3 DefaultTimeBar for a large Popup-style cyan SeekBar
                val density = ctx.resources.displayMetrics.density
                fun dpVal(value: Int): Int = (value * density).roundToInt()
                val exoProgress = findViewById<View>(androidx.media3.ui.R.id.exo_progress)
                val progressParent = exoProgress?.parent as? ViewGroup
                if (exoProgress != null && progressParent != null) {
                    val idx = progressParent.indexOfChild(exoProgress)
                    val oldLp = exoProgress.layoutParams
                    exoProgress.visibility = View.GONE
                    val customBar = CyanSeekTimeBar(ctx).apply {
                        id = View.generateViewId()
                        tag = "jaecoo_cyan_seekbar"
                        bindPlayer(wrappedPlayer)
                    }
                    val newLp = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dpVal(62)
                    ).apply {
                        gravity = Gravity.BOTTOM
                        bottomMargin = (oldLp as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: dpVal(54)
                    }
                    progressParent.addView(customBar, idx, newLp)
                }

                // Ensure rewind/fast-forward second buttons stay hidden
                findViewById<View>(androidx.media3.ui.R.id.exo_rew_with_amount)?.visibility = View.GONE
                findViewById<View>(androidx.media3.ui.R.id.exo_ffwd_with_amount)?.visibility = View.GONE
                findViewById<View>(androidx.media3.ui.R.id.exo_rew)?.visibility = View.GONE
                findViewById<View>(androidx.media3.ui.R.id.exo_ffwd)?.visibility = View.GONE

                if (largeCenterControls) {
                    val density = ctx.resources.displayMetrics.density
                    fun dp(value: Int): Int = (value * density).roundToInt()

                    fun styleCenterButton(
                        viewId: Int,
                        sizeDp: Int,
                        paddingDp: Int,
                        marginHorizontalDp: Int,
                        useCircleBg: Boolean
                    ) {
                        val btn = findViewById<View>(viewId) as? ImageButton ?: return
                        val lp = (btn.layoutParams as? ViewGroup.MarginLayoutParams)
                            ?: ViewGroup.MarginLayoutParams(dp(sizeDp), dp(sizeDp))
                        lp.width = dp(sizeDp)
                        lp.height = dp(sizeDp)
                        lp.marginStart = dp(marginHorizontalDp)
                        lp.marginEnd = dp(marginHorizontalDp)
                        btn.layoutParams = lp
                        val pad = dp(paddingDp)
                        btn.setPadding(pad, pad, pad, pad)
                        btn.scaleType = ImageView.ScaleType.FIT_CENTER
                        if (useCircleBg) {
                            btn.background = ContextCompat.getDrawable(ctx, R.drawable.popup_btn_circle_bg)
                        }
                    }

                    styleCenterButton(
                        viewId = androidx.media3.ui.R.id.exo_prev,
                        sizeDp = 86,
                        paddingDp = 18,
                        marginHorizontalDp = 10,
                        useCircleBg = true
                    )
                    styleCenterButton(
                        viewId = androidx.media3.ui.R.id.exo_play_pause,
                        sizeDp = 104,
                        paddingDp = 6,
                        marginHorizontalDp = 22,
                        useCircleBg = false
                    )
                    styleCenterButton(
                        viewId = androidx.media3.ui.R.id.exo_next,
                        sizeDp = 86,
                        paddingDp = 18,
                        marginHorizontalDp = 10,
                        useCircleBg = true
                    )
                }

                val detector = GestureDetector(
                    ctx,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onDoubleTap(e: MotionEvent): Boolean {
                            if (!currentCanDoubleTap.value) return false
                            val isLeftHalf = e.x < (width / 2f)
                            currentOnSeek.value(if (isLeftHalf) -10_000L else 10_000L)
                            return true
                        }
                    }
                )
                setOnTouchListener { _, event ->
                    detector.onTouchEvent(event)
                    false
                }
            }
        },
        update = { view ->
            if (view.player !== wrappedPlayer) {
                view.player = wrappedPlayer
                view.findViewWithTag<CyanSeekTimeBar>("jaecoo_cyan_seekbar")?.bindPlayer(wrappedPlayer)
            }
            val prevNextKey = (if (canSkipPrevious) 1 else 0) or (if (canSkipNext) 2 else 0)
            if (view.tag != prevNextKey) {
                view.tag = prevNextKey
                view.setShowPreviousButton(true)
                view.setShowNextButton(true)
            }
        },
        onRelease = { view ->
            view.findViewWithTag<CyanSeekTimeBar>("jaecoo_cyan_seekbar")?.release()
            view.setOnTouchListener(null)
            view.player = null
        }
    )
}

@Composable
private fun FullscreenPlayerDialog(
    player: ExoPlayer,
    playerState: PlayerUiState,
    title: String,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectQuality: (Int) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenPopup: () -> Unit,
    onDismiss: () -> Unit
) {
    var showQualityMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    val activeMedia = playerState.activeMedia

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            var fullSeekFeedback by remember { mutableStateOf<Pair<Long, Long>?>(null) }
            LaunchedEffect(fullSeekFeedback) {
                if (fullSeekFeedback != null) {
                    delay(850L)
                    fullSeekFeedback = null
                }
            }

            ExoPlayerSurface(
                player = player,
                canDoubleTapSeek = activeMedia is ActiveMedia.YouTube,
                onDoubleTapSeek = { delta ->
                    onSeekRelative(delta)
                    fullSeekFeedback = delta to System.currentTimeMillis()
                },
                canSkipPrevious = activeMedia is ActiveMedia.YouTube,
                canSkipNext = activeMedia is ActiveMedia.YouTube,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                modifier = Modifier.fillMaxSize()
            )

            fullSeekFeedback?.let { (delta, _) ->
                val isRewind = delta < 0
                Box(
                    modifier = Modifier
                        .align(if (isRewind) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 42.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(16.dp))
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = if (isRewind) tr("⏪ -10 วิ", "⏪ -10s") else tr("+10 วิ ⏩", "+10s ⏩"),
                        color = AccentCyan,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Top SmartTube OSD bar positioned safely below car head-unit top status zone
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 56.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .background(Color(0xAA000000), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )

                    Button(
                        onClick = onOpenPopup,
                        modifier = Modifier.height(44.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = Color(0xFF031525)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Popup", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Popup", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(Icons.Default.FullscreenExit, contentDescription = tr("ออกเต็มจอ", "Exit fullscreen"), tint = Color.White)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("ย่อจอ", "Exit"), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (activeMedia is ActiveMedia.YouTube) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onSeekRelative(-10_000L) },
                            modifier = Modifier.height(44.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White)
                        }
                        Button(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.height(44.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                            contentPadding = PaddingValues(horizontal = 14.dp)
                        ) {
                            Icon(
                                if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.White
                            )
                        }
                        Button(
                            onClick = { onSeekRelative(10_000L) },
                            modifier = Modifier.height(44.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White)
                        }

                        Box {
                            Button(
                                onClick = { showSpeedMenu = true },
                                modifier = Modifier.height(44.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Text("${playerState.playbackSpeed}x", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                            DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                PlaybackSpeeds.forEach { spd ->
                                    DropdownMenuItem(
                                        text = { Text("${spd}x") },
                                        onClick = {
                                            showSpeedMenu = false
                                            onSelectSpeed(spd)
                                        }
                                    )
                                }
                            }
                        }

                        if (activeMedia.options.size > 1) {
                            Box {
                                Button(
                                    onClick = { showQualityMenu = true },
                                    modifier = Modifier.height(44.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    Text(
                                        activeMedia.options.getOrNull(activeMedia.selectedIndex)?.label ?: "Auto",
                                        color = AccentCyan,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                                    activeMedia.options.forEachIndexed { idx, opt ->
                                        DropdownMenuItem(
                                            text = { Text(opt.label) },
                                            onClick = {
                                                showQualityMenu = false
                                                onSelectQuality(idx)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (activeMedia.audioTracks.isNotEmpty()) {
                            val currentAudioLabel = activeMedia.audioTracks
                                .getOrNull(activeMedia.selectedAudioIndex)?.label ?: "เสียงหลัก"
                            Box {
                                Button(
                                    onClick = { if (activeMedia.audioTracks.size > 1) showAudioMenu = true },
                                    modifier = Modifier.height(44.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E293B)),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Language,
                                        contentDescription = "ภาษาเสียง",
                                        tint = if (activeMedia.audioTracks.size > 1) AccentCyan else TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = currentAudioLabel,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                                DropdownMenu(expanded = showAudioMenu, onDismissRequest = { showAudioMenu = false }) {
                                    activeMedia.audioTracks.forEachIndexed { idx, track ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = track.label,
                                                    fontWeight = if (idx == activeMedia.selectedAudioIndex) {
                                                        FontWeight.Bold
                                                    } else {
                                                        FontWeight.Normal
                                                    }
                                                )
                                            },
                                            onClick = {
                                                showAudioMenu = false
                                                onSelectAudioTrack(idx)
                                            }
                                        )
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
