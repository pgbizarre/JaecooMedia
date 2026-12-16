package com.jaecoo.gmaps.music

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MusicPlayerManager(
    context: Context,
    private val repo: YouTubeMusicRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(MusicPlayerState())
    val state: StateFlow<MusicPlayerState> = _state.asStateFlow()

    private var playJob: Job? = null
    private var progressJob: Job? = null
    private var currentOptions: List<MusicStreamOption> = emptyList()
    private var currentOptionIdx = 0

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(12_000, 45_000, 800, 2_000)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setLoadControl(loadControl)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true // Automatic AudioFocus handling: pauses JaecooMedia / other players cleanly
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = player.duration.takeIf { it > 0L } ?: 0L
                _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
                if (playbackState == Player.STATE_ENDED) {
                    playNext()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Try next extracted stream option (e.g. progressive MP4 if audio-only failed)
                val nextIdx = currentOptionIdx + 1
                if (nextIdx < currentOptions.size) {
                    currentOptionIdx = nextIdx
                    loadStreamOption(currentOptions[nextIdx])
                } else {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "เล่นเพลงนี้ไม่สำเร็จ: ${error.errorCodeName}"
                        )
                    }
                }
            }
        })

        progressJob = scope.launch {
            while (isActive) {
                if (_state.value.currentTrack != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(500L)
            }
        }
    }

    fun playTrack(track: MusicTrackItem, queueList: List<MusicTrackItem>? = null) {
        val normalizedUrl = repo.normalizeMusicUrl(track.url)
        val cleanTrack = track.copy(url = normalizedUrl)
        val list = if (!queueList.isNullOrEmpty()) {
            val mapped = queueList.map { it.copy(url = repo.normalizeMusicUrl(it.url)) }
            if (mapped.any { it.url == cleanTrack.url }) mapped else listOf(cleanTrack) + mapped
        } else {
            val existing = _state.value.queue
            if (existing.any { it.url == cleanTrack.url }) existing else listOf(cleanTrack) + existing
        }
        val idx = list.indexOfFirst { it.url == cleanTrack.url }.coerceAtLeast(0)

        _state.update {
            it.copy(
                currentTrack = cleanTrack,
                queue = list,
                currentIndex = idx,
                isResolvingStream = true,
                errorMessage = null,
                positionMs = 0L,
                durationMs = cleanTrack.durationSeconds * 1000L
            )
        }

        playJob?.cancel()
        playJob = scope.launch {
            val extracted = repo.extractPlayableStream(cleanTrack.url).getOrElse { err ->
                _state.update {
                    it.copy(
                        isResolvingStream = false,
                        isPlaying = false,
                        errorMessage = err.message ?: "โหลดเพลงไม่สำเร็จ"
                    )
                }
                return@launch
            }

            val updatedTrack = extracted.track
            repo.recordLocalHistory(updatedTrack)

            // Append related music tracks if queue has no next songs
            val baseQueue = _state.value.queue.toMutableList()
            if (idx in baseQueue.indices) {
                baseQueue[idx] = updatedTrack
            }
            if (idx >= baseQueue.lastIndex && extracted.relatedTracks.isNotEmpty()) {
                val existingUrls = baseQueue.map { it.url }.toSet()
                val extras = extracted.relatedTracks
                    .map { it.copy(url = repo.normalizeMusicUrl(it.url)) }
                    .filter { it.url !in existingUrls }
                    .take(15)
                baseQueue.addAll(extras)
            }

            currentOptions = buildPreferredStreamOptions(extracted.options)
            currentOptionIdx = 0

            _state.update {
                it.copy(
                    currentTrack = updatedTrack,
                    queue = baseQueue,
                    isResolvingStream = false
                )
            }

            val opt = currentOptions.firstOrNull()
            if (opt != null) {
                loadStreamOption(opt)
            } else {
                _state.update { it.copy(errorMessage = "ไม่พบสตรีมเสียงสำหรับเพลงนี้") }
            }
        }
    }

    fun playPlaylist(tracks: List<MusicTrackItem>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        playTrack(tracks[safeIdx], tracks)
    }

    private fun buildPreferredStreamOptions(raw: List<MusicStreamOption>): List<MusicStreamOption> {
        val result = mutableListOf<MusicStreamOption>()
        // Prefer progressive 360p/480p MP4 so Popup can also render MV video cleanly, or audio-only fallback
        val sortedVideo = raw.filter { !it.isHls }.sortedBy { if (it.height in 360..480) 0 else 1 }
        sortedVideo.forEach { result.add(it) }
        raw.filter { it.isHls }.forEach { result.add(it) }
        raw.firstOrNull { !it.audioOnlyUrl.isNullOrBlank() }?.let { audioOpt ->
            result.add(
                audioOpt.copy(
                    label = "Audio",
                    streamUrl = audioOpt.audioOnlyUrl!!,
                    audioOnlyUrl = null
                )
            )
        }
        return result.distinctBy { it.streamUrl }
    }

    private fun loadStreamOption(opt: MusicStreamOption) {
        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(opt.userAgent.ifBlank { DownloaderImpl.USER_AGENT })
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(25_000)

        val mediaItem = MediaItem.fromUri(Uri.parse(opt.streamUrl))
        val source = if (opt.isHls) {
            HlsMediaSource.Factory(factory).createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(factory).createMediaSource(mediaItem)
        }

        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    fun enqueueTrack(track: MusicTrackItem) {
        val clean = track.copy(url = repo.normalizeMusicUrl(track.url))
        val cur = _state.value.queue
        if (cur.none { it.url == clean.url }) {
            _state.update { it.copy(queue = cur + clean) }
        }
        if (_state.value.currentTrack == null) {
            playTrack(clean)
        }
    }

    fun togglePlayPause() {
        if (_state.value.currentTrack == null) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun playNext() {
        val st = _state.value
        val nextIdx = st.currentIndex + 1
        if (nextIdx in st.queue.indices) {
            playTrack(st.queue[nextIdx], st.queue)
        }
    }

    fun playPrevious() {
        val st = _state.value
        if (player.currentPosition > 4_000L) {
            player.seekTo(0L)
            return
        }
        val prevIdx = st.currentIndex - 1
        if (prevIdx in st.queue.indices) {
            playTrack(st.queue[prevIdx], st.queue)
        }
    }

    fun seekTo(ms: Long) {
        val dur = player.duration
        if (dur > 0L) {
            player.seekTo(ms.coerceIn(0L, dur))
        }
    }

    fun setPopupActive(active: Boolean) {
        _state.update { it.copy(isPopupActive = active) }
    }

    fun stopAndClear() {
        playJob?.cancel()
        player.stop()
        player.clearMediaItems()
        _state.update {
            MusicPlayerState(isPopupActive = false)
        }
    }
}
