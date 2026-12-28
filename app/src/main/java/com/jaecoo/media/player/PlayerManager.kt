package com.jaecoo.media.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.data.DownloaderImpl
import com.jaecoo.media.data.M3uChannel
import com.jaecoo.media.data.RadioStation
import com.jaecoo.media.data.YouTubeAudioTrack
import com.jaecoo.media.data.YouTubePlaybackTracking
import com.jaecoo.media.data.YouTubeRepository
import com.jaecoo.media.data.YouTubeStreamOption
import com.jaecoo.media.data.YouTubeVideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class YouTubeHttpRecoveryRequest(
    val video: YouTubeVideoItem,
    val seekPositionMs: Long = 0L,
    val failedClient: String = ""
)

sealed interface YouTubeWatchEvent {
    data class Started(
        val video: YouTubeVideoItem,
        val tracking: YouTubePlaybackTracking?
    ) : YouTubeWatchEvent

    data class Progress(
        val video: YouTubeVideoItem,
        val tracking: YouTubePlaybackTracking?,
        val startSec: Long,
        val endSec: Long,
        val state: String,
        val isFinal: Boolean
    ) : YouTubeWatchEvent

    data class PositionSnapshot(
        val video: YouTubeVideoItem,
        val positionMs: Long,
        val durationMs: Long
    ) : YouTubeWatchEvent
}

enum class YouTubeStartQualityMode(val label: String, val labelEn: String) {
    FIXED_720(
        "720p ทันที (แนะนำ - โหลดแบ่งก้อน 2MB ลื่นไม่ค้าง)",
        "720p Instant (Recommended - 2MB chunked, smooth)"
    ),
    FIXED_480(
        "480p ลื่นตลอด (ประหยัดเน็ต)",
        "480p Smooth Playback (Data Saver)"
    ),
    AUTO_480_TO_720(
        "เริ่ม 480p -> ขยับ 720p อัตโนมัติ (มีจังหวะรีโหลดสั้นๆ)",
        "Start 480p -> Auto step up to 720p (brief reload)"
    )
}

enum class YouTubeRepeatMode {
    OFF,
    REPEAT_ALL,
    REPEAT_ONE
}

data class PlayerUiState(
    val activeMedia: ActiveMedia? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isPopupActive: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val audioGainDb: Int = 0,
    val systemVolumePercent: Int = 50,
    val isSystemVolumeFixed: Boolean = false,
    val autoSystemVolumeEnabled: Boolean = false,
    val targetSystemVolumePercent: Int = 80,
    val youtubeStartQualityMode: YouTubeStartQualityMode = YouTubeStartQualityMode.FIXED_720,
    val youtubeRepeatMode: YouTubeRepeatMode = YouTubeRepeatMode.OFF,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class PlayerManager(context: Context) {
    private val appContext = context.applicationContext
    private val audioPrefs = appContext.getSharedPreferences("audio_prefs", Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            audioGainDb = audioPrefs.getInt(KEY_AUDIO_GAIN_DB, 0).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB),
            isSystemVolumeFixed = audioManager.isVolumeFixed,
            autoSystemVolumeEnabled = audioPrefs.getBoolean(KEY_AUTO_SYS_VOL_ENABLED, false),
            targetSystemVolumePercent = audioPrefs.getInt(KEY_AUTO_SYS_VOL_PERCENT, 80).coerceIn(10, 100),
            youtubeStartQualityMode = loadStartQualityMode(),
            youtubeRepeatMode = loadRepeatMode()
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var smoothUpgradeJob: Job? = null
    private var watchHeartbeatJob: Job? = null
    private var localPositionJob: Job? = null
    private var liveWatchdogJob: Job? = null
    private var userLockedQualityForCurrentVideo = false

    private val _youTubeEndedEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val youTubeEndedEvents: SharedFlow<String> = _youTubeEndedEvents.asSharedFlow()

    private val _youTubeRecoveryEvents = MutableSharedFlow<YouTubeHttpRecoveryRequest>(extraBufferCapacity = 4)
    val youTubeRecoveryEvents: SharedFlow<YouTubeHttpRecoveryRequest> = _youTubeRecoveryEvents.asSharedFlow()

    private val _youTubeSkipEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val youTubeSkipEvents: SharedFlow<Int> = _youTubeSkipEvents.asSharedFlow()

    private val _youTubePlayItemEvents = MutableSharedFlow<YouTubeVideoItem>(extraBufferCapacity = 4)
    val youTubePlayItemEvents: SharedFlow<YouTubeVideoItem> = _youTubePlayItemEvents.asSharedFlow()

    private val _youTubeWatchEvents = MutableSharedFlow<YouTubeWatchEvent>(extraBufferCapacity = 16)
    val youTubeWatchEvents: SharedFlow<YouTubeWatchEvent> = _youTubeWatchEvents.asSharedFlow()

    private val queueLock = Any()
    private val _playNextQueue = MutableStateFlow<List<YouTubeVideoItem>>(emptyList())
    val playNextQueue: StateFlow<List<YouTubeVideoItem>> = _playNextQueue.asStateFlow()

    private val _customQueuedUrls = MutableStateFlow<Set<String>>(emptySet())
    val customQueuedUrls: StateFlow<Set<String>> = _customQueuedUrls.asStateFlow()

    private var activeWatchVideo: YouTubeVideoItem? = null
    private var activeWatchTracking: YouTubePlaybackTracking? = null
    private var hasNotifiedWatchStart = false
    private var lastReportedWatchSec = 0L

    private val triedOptionIndicesForCurrentVideo = mutableSetOf<Int>()
    private var currentSourceClient: String = ""
    private var recoveryAttemptsInBurst = 0
    private var recoveryResetJob: Job? = null

    @Volatile
    private var hasEmittedEndedForCurrentItem = false

    private val gainAudioProcessor = GainAudioProcessor()
    private var detectedVolumeFixed: Boolean = audioManager.isVolumeFixed

    private val trackSelector = DefaultTrackSelector(appContext).apply {
        setParameters(
            buildUponParameters()
                .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                .setMaxVideoSize(1280, 720)
                .setExceedVideoConstraintsIfNecessary(true)
        )
    }

    private var adaptiveFallbackStep = 0

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            15_000,
            50_000,
            1_000,
            2_500
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    private val renderersFactory = object : DefaultRenderersFactory(appContext) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(gainAudioProcessor))
                .build()
        }
    }.setEnableDecoderFallback(true)

    val player: ExoPlayer = ExoPlayer.Builder(
        appContext,
        renderersFactory
    )
        .setTrackSelector(trackSelector)
        .setLoadControl(loadControl)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val streamOkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val streamLoadErrorHandlingPolicy = object : DefaultLoadErrorHandlingPolicy(4) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val httpErr = findHttpStatusException(loadErrorInfo.exception)
            if (httpErr != null && httpErr.responseCode in NON_RETRYABLE_HTTP_CODES) {
                return C.TIME_UNSET
            }
            return super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    private fun findHttpStatusException(throwable: Throwable?): HttpDataSource.InvalidResponseCodeException? {
        var cur = throwable
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is HttpDataSource.InvalidResponseCodeException) return cur
            cur = cur.cause
            depth++
        }
        return null
    }

    private fun createHttpDataSourceFactory(
        allowChunking: Boolean,
        preferredUserAgent: String = ""
    ): DataSource.Factory = DataSource.Factory {
        OkHttpStreamDataSource(
            client = streamOkHttpClient,
            userAgent = preferredUserAgent.ifBlank { DownloaderImpl.USER_AGENT },
            allowChunking = allowChunking
        )
    }

    init {
        if (_uiState.value.autoSystemVolumeEnabled) {
            applySystemVolumePercent(_uiState.value.targetSystemVolumePercent)
        } else {
            refreshSystemVolumeState()
        }
        applyAudioGainInternal(_uiState.value.audioGainDb)

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    scheduleRecoveryBurstReset()
                } else {
                    recoveryResetJob?.cancel()
                }
                if (_uiState.value.activeMedia is ActiveMedia.YouTube) {
                    if (isPlaying) {
                        onYouTubePlayingStartedOrResumed()
                    } else {
                        watchHeartbeatJob?.cancel()
                        localPositionJob?.cancel()
                        emitLocalPositionSnapshot()
                        flushWatchProgress(state = "paused", isFinal = false)
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    hasEmittedEndedForCurrentItem = false
                    if (player.isPlaying) {
                        scheduleRecoveryBurstReset()
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    recoveryResetJob?.cancel()
                    watchHeartbeatJob?.cancel()
                    localPositionJob?.cancel()
                    val endedYt = _uiState.value.activeMedia as? ActiveMedia.YouTube
                    if (endedYt != null && !endedYt.video.isLive) {
                        val dur = player.duration.coerceAtLeast(endedYt.video.durationSeconds * 1000L)
                        _youTubeWatchEvents.tryEmit(
                            YouTubeWatchEvent.PositionSnapshot(
                                video = endedYt.video,
                                positionMs = dur.coerceAtLeast(1L),
                                durationMs = dur.coerceAtLeast(1L)
                            )
                        )
                    }
                    flushWatchProgress(state = "ended", isFinal = true)
                    val yt = _uiState.value.activeMedia as? ActiveMedia.YouTube
                    if (yt != null && yt.video.isLive && recoveryAttemptsInBurst < MAX_RECOVERY_ATTEMPTS_PER_BURST) {
                        triggerRemoteYouTubeRecovery(yt.video, 0L)
                        return
                    }
                    if (yt != null && !yt.video.isLive && _uiState.value.youtubeRepeatMode == YouTubeRepeatMode.REPEAT_ONE) {
                        hasEmittedEndedForCurrentItem = false
                        player.seekTo(0L)
                        player.playWhenReady = true
                        return
                    }
                    if (yt != null && !hasEmittedEndedForCurrentItem) {
                        hasEmittedEndedForCurrentItem = true
                        _youTubeEndedEvents.tryEmit(yt.video.url)
                    }
                }
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                recoveryResetJob?.cancel()
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    player.playWhenReady = true
                    return
                }
                if (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
                ) {
                    val yt = _uiState.value.activeMedia as? ActiveMedia.YouTube
                    if (yt != null && yt.selectedIndex + 1 < yt.options.size) {
                        selectYouTubeQuality(yt.selectedIndex + 1)
                        return
                    }
                    if (adaptiveFallbackStep < 2) {
                        adaptiveFallbackStep++
                        val (w, h) = if (adaptiveFallbackStep == 1) 854 to 480 else 640 to 360
                        trackSelector.setParameters(
                            trackSelector.buildUponParameters()
                                .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                                .setMaxVideoSize(w, h)
                                .setExceedVideoConstraintsIfNecessary(true)
                        )
                        player.prepare()
                        player.playWhenReady = true
                        return
                    }
                }
                val yt = _uiState.value.activeMedia as? ActiveMedia.YouTube
                if (yt != null && shouldAttemptYouTubeRecovery(error, yt.video.isLive)) {
                    val untriedIndices = yt.options.indices.filter { it !in triedOptionIndicesForCurrentVideo }
                    val httpErr = findHttpStatusException(error)
                    val isFatalHttpBlock = httpErr != null && httpErr.responseCode in setOf(403, 405)
                    val currentOpt = yt.options.getOrNull(yt.selectedIndex)
                    val nextIdx = if (yt.video.isLive) {
                        untriedIndices.firstOrNull { yt.options[it].isHls }
                    } else if (isFatalHttpBlock) {
                        untriedIndices.firstOrNull { yt.options[it].isHls }
                            ?: untriedIndices.firstOrNull { idx ->
                                yt.options[idx].audioUrl == null && currentOpt?.audioUrl != null
                            }
                    } else {
                        untriedIndices.firstOrNull { yt.options[it].isHls }
                            ?: untriedIndices.firstOrNull { yt.options[it].audioUrl == null }
                            ?: untriedIndices.firstOrNull()
                    }
                    if (nextIdx != null) {
                        applyQualitySwitch(nextIdx, isUserChoice = false)
                        return
                    }
                    if (recoveryAttemptsInBurst < MAX_RECOVERY_ATTEMPTS_PER_BURST) {
                        val pos = if (yt.video.isLive) 0L else player.currentPosition.coerceAtLeast(0L)
                        triggerRemoteYouTubeRecovery(yt.video, pos)
                        return
                    }
                }
                val causeHint = error.cause?.let { c ->
                    val msg = c.message?.trim()?.take(80)?.takeIf { it.isNotBlank() }
                    if (msg != null) " (${c.javaClass.simpleName}: $msg)" else " (${c.javaClass.simpleName})"
                }.orEmpty()
                val clientHint = if (currentSourceClient.isNotBlank()) " [$currentSourceClient]" else ""
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "เล่นวิดีโอไม่สำเร็จ: ${error.errorCodeName}$causeHint$clientHint"
                    )
                }
            }
        })
    }

    private fun shouldAttemptYouTubeRecovery(error: PlaybackException, isLive: Boolean): Boolean {
        if (isLive) return true
        if (error.cause is HttpDataSource.InvalidResponseCodeException) return true
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> true
            else -> false
        }
    }

    private fun triggerRemoteYouTubeRecovery(video: YouTubeVideoItem, seekPositionMs: Long) {
        recoveryAttemptsInBurst++
        liveWatchdogJob?.cancel()
        smoothUpgradeJob?.cancel()
        recoveryResetJob?.cancel()
        _uiState.update { it.copy(isBuffering = true, errorMessage = null) }
        _youTubeRecoveryEvents.tryEmit(
            YouTubeHttpRecoveryRequest(
                video = video,
                seekPositionMs = seekPositionMs,
                failedClient = currentSourceClient
            )
        )
    }

    private fun scheduleRecoveryBurstReset() {
        if (recoveryAttemptsInBurst == 0) return
        if (recoveryResetJob?.isActive == true) return
        recoveryResetJob = managerScope.launch {
            delay(30_000L)
            if (player.isPlaying && player.playbackState == Player.STATE_READY) {
                recoveryAttemptsInBurst = 0
            }
        }
    }

    fun playM3u(channel: M3uChannel) {
        clearWatchSession()
        stopInternal()
        resetAdaptiveTrackConstraint(1280, 720)
        player.setPlaybackSpeed(1.0f)
        _uiState.update {
            it.copy(
                activeMedia = ActiveMedia.M3u(channel),
                isBuffering = true,
                playbackSpeed = 1.0f,
                errorMessage = null
            )
        }
        val mediaItem = MediaItem.fromUri(channel.url)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
    }

    fun playRadio(station: RadioStation) {
        clearWatchSession()
        stopInternal()
        player.setPlaybackSpeed(1.0f)
        _uiState.update {
            it.copy(
                activeMedia = ActiveMedia.Radio(station),
                isBuffering = true,
                playbackSpeed = 1.0f,
                errorMessage = null
            )
        }
        val mediaItem = MediaItem.fromUri(station.streamUrl)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
    }

    fun playYouTube(
        video: YouTubeVideoItem,
        options: List<YouTubeStreamOption>,
        audioTracks: List<YouTubeAudioTrack> = emptyList(),
        selectedAudioIndex: Int = 0,
        relatedVideos: List<YouTubeVideoItem> = emptyList(),
        preferredHeight: Int = 720,
        initialSeekPositionMs: Long = 0L,
        isRecoveryAttempt: Boolean = false,
        tracking: YouTubePlaybackTracking? = null,
        sourceClient: String = "",
        isOffline: Boolean = false
    ) {
        if (options.isEmpty()) return
        if (!isRecoveryAttempt || activeWatchVideo?.url != video.url) {
            clearWatchSession()
            activeWatchVideo = video
            activeWatchTracking = tracking
            hasNotifiedWatchStart = false
            lastReportedWatchSec = (initialSeekPositionMs.coerceAtLeast(0L) / 1000L)
            recoveryAttemptsInBurst = 0
        } else if (tracking != null) {
            activeWatchTracking = tracking
        }
        currentSourceClient = sourceClient
        userLockedQualityForCurrentVideo = false
        triedOptionIndicesForCurrentVideo.clear()
        val startMode = _uiState.value.youtubeStartQualityMode
        val effectiveStartHeight = when (startMode) {
            YouTubeStartQualityMode.AUTO_480_TO_720, YouTubeStartQualityMode.FIXED_480 -> minOf(preferredHeight, 480)
            YouTubeStartQualityMode.FIXED_720 -> preferredHeight
        }
        resetAdaptiveTrackConstraint(if (effectiveStartHeight > 720) 1920 else 1280, effectiveStartHeight.coerceAtLeast(360))
        val preferredIdx = options.indexOfFirst { it.height in 1..effectiveStartHeight }
            .takeIf { it >= 0 }
            ?: options.lastIndex
        triedOptionIndicesForCurrentVideo.add(preferredIdx)
        val safeAudioIdx = if (audioTracks.isNotEmpty()) {
            selectedAudioIndex.coerceIn(0, audioTracks.lastIndex)
        } else {
            0
        }
        val mergedRelated = if (isRecoveryAttempt) {
            (_uiState.value.activeMedia as? ActiveMedia.YouTube)?.relatedVideos
                ?: mergeWithCustomQueue(video.url, relatedVideos)
        } else {
            mergeWithCustomQueue(video.url, relatedVideos)
        }
        playYouTubeAtIndex(
            video = video,
            options = options,
            index = preferredIdx,
            audioTracks = audioTracks,
            audioIndex = safeAudioIdx,
            relatedVideos = mergedRelated,
            seekPositionMs = initialSeekPositionMs,
            isOffline = isOffline
        )
        if (!isOffline) {
            scheduleAutoQualityUpgradeIfNeeded(preferredHeight)
        }
    }

    private fun syncActiveRelatedQueue(queue: List<YouTubeVideoItem>) {
        _uiState.update { state ->
            val cur = state.activeMedia as? ActiveMedia.YouTube ?: return@update state
            state.copy(activeMedia = cur.copy(relatedVideos = queue))
        }
    }

    private fun mergeWithCustomQueue(
        currentVideoUrl: String,
        incomingRelated: List<YouTubeVideoItem>
    ): List<YouTubeVideoItem> = synchronized(queueLock) {
        val currentCustom = _customQueuedUrls.value
        val preservedCustom = _playNextQueue.value.filter {
            it.url.isNotBlank() && it.url != currentVideoUrl && currentCustom.contains(it.url)
        }
        val merged = (preservedCustom + incomingRelated)
            .filter { it.url.isNotBlank() && it.url != currentVideoUrl }
            .distinctBy { it.url }
        _customQueuedUrls.value = preservedCustom.map { it.url }.toSet()
        _playNextQueue.value = merged
        merged
    }

    fun updateYouTubeRelatedVideos(videoUrl: String, relatedVideos: List<YouTubeVideoItem>) {
        if (relatedVideos.isEmpty()) return
        val cur = _uiState.value.activeMedia as? ActiveMedia.YouTube ?: return
        if (cur.video.url != videoUrl) return
        val merged = mergeWithCustomQueue(videoUrl, relatedVideos)
        syncActiveRelatedQueue(merged)
    }

    fun addToPlayNextQueue(video: YouTubeVideoItem): Int = synchronized(queueLock) {
        if (video.url.isBlank()) return -1
        val curUrl = (_uiState.value.activeMedia as? ActiveMedia.YouTube)?.video?.url
        if (video.url == curUrl) return 0

        val currentCustom = _customQueuedUrls.value
        val base = _playNextQueue.value.filter { it.url.isNotBlank() && it.url != curUrl && it.url != video.url }
        val insertIdx = base.indexOfFirst { !currentCustom.contains(it.url) }
            .let { if (it < 0) base.size else it }
        val updated = base.toMutableList().apply { add(insertIdx, video) }

        _customQueuedUrls.value = currentCustom + video.url
        _playNextQueue.value = updated
        syncActiveRelatedQueue(updated)
        insertIdx + 1
    }

    fun movePlayNextItem(index: Int, delta: Int): List<YouTubeVideoItem> =
        movePlayNextToIndex(index, index + delta)

    fun movePlayNextToFirst(index: Int): List<YouTubeVideoItem> =
        movePlayNextToIndex(index, 0)

    private fun movePlayNextToIndex(fromIndex: Int, toIndex: Int): List<YouTubeVideoItem> = synchronized(queueLock) {
        val list = _playNextQueue.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return list

        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)

        val pinned = _customQueuedUrls.value.toMutableSet()
        if (toIndex == 0 && fromIndex > 1) {
            pinned.add(item.url)
        } else {
            val pinCount = (maxOf(fromIndex, toIndex) + 1).coerceAtMost(list.size)
            for (i in 0 until pinCount) {
                pinned.add(list[i].url)
            }
        }
        _customQueuedUrls.value = pinned
        _playNextQueue.value = list
        syncActiveRelatedQueue(list)
        list
    }

    fun removeFromPlayNextQueue(index: Int = -1, url: String = ""): List<YouTubeVideoItem> = synchronized(queueLock) {
        val list = _playNextQueue.value.toMutableList()
        val removedUrl = if (index in list.indices && (url.isBlank() || list[index].url == url)) {
            list.removeAt(index).url
        } else if (url.isNotBlank()) {
            val idx = list.indexOfFirst { it.url == url }
            if (idx >= 0) list.removeAt(idx).url else url
        } else {
            ""
        }
        if (removedUrl.isNotBlank()) {
            _customQueuedUrls.value = _customQueuedUrls.value - removedUrl
        }
        _playNextQueue.value = list
        syncActiveRelatedQueue(list)
        list
    }

    fun clearPlayNextQueue(keepAutoRelated: Boolean = false): List<YouTubeVideoItem> = synchronized(queueLock) {
        val prevCustom = _customQueuedUrls.value
        _customQueuedUrls.value = emptySet()
        val updated = if (keepAutoRelated) {
            _playNextQueue.value.filterNot { prevCustom.contains(it.url) }
        } else {
            emptyList()
        }
        _playNextQueue.value = updated
        syncActiveRelatedQueue(updated)
        updated
    }

    fun consumeNextFromPlayNextQueue(
        endedVideoUrl: String,
        endedVideo: YouTubeVideoItem? = null
    ): YouTubeVideoItem? = synchronized(queueLock) {
        val remaining = _playNextQueue.value.filter { it.url.isNotBlank() && it.url != endedVideoUrl }
        val next = remaining.firstOrNull() ?: return null
        var rest = remaining.drop(1)
        if (_uiState.value.youtubeRepeatMode == YouTubeRepeatMode.REPEAT_ALL &&
            endedVideo != null &&
            endedVideo.url.isNotBlank() &&
            rest.none { it.url == endedVideo.url }
        ) {
            rest = rest + endedVideo
        }
        _customQueuedUrls.value = _customQueuedUrls.value - next.url - endedVideoUrl
        _playNextQueue.value = rest
        syncActiveRelatedQueue(rest)
        next
    }

    fun requestPlayYouTubeItem(video: YouTubeVideoItem) {
        if (video.url.isNotBlank()) {
            _youTubePlayItemEvents.tryEmit(video)
        }
    }

    fun cycleYouTubeRepeatMode() {
        val nextMode = when (_uiState.value.youtubeRepeatMode) {
            YouTubeRepeatMode.OFF -> YouTubeRepeatMode.REPEAT_ALL
            YouTubeRepeatMode.REPEAT_ALL -> YouTubeRepeatMode.REPEAT_ONE
            YouTubeRepeatMode.REPEAT_ONE -> YouTubeRepeatMode.OFF
        }
        setYouTubeRepeatMode(nextMode)
    }

    fun setYouTubeRepeatMode(mode: YouTubeRepeatMode) {
        audioPrefs.edit().putString(KEY_YT_REPEAT_MODE, mode.name).apply()
        _uiState.update { it.copy(youtubeRepeatMode = mode) }
    }

    private fun loadRepeatMode(): YouTubeRepeatMode {
        val raw = audioPrefs.getString(KEY_YT_REPEAT_MODE, null)
        return YouTubeRepeatMode.entries.firstOrNull { it.name == raw }
            ?: YouTubeRepeatMode.OFF
    }

    fun setYouTubeStartQualityMode(mode: YouTubeStartQualityMode) {
        audioPrefs.edit().putString(KEY_YT_START_QUALITY_MODE, mode.name).apply()
        _uiState.update { it.copy(youtubeStartQualityMode = mode) }
    }

    private fun loadStartQualityMode(): YouTubeStartQualityMode {
        val raw = audioPrefs.getString(KEY_YT_START_QUALITY_MODE, null)
        return YouTubeStartQualityMode.entries.firstOrNull { it.name == raw }
            ?: YouTubeStartQualityMode.FIXED_720
    }

    private fun scheduleAutoQualityUpgradeIfNeeded(targetHeight: Int) {
        smoothUpgradeJob?.cancel()
        if (_uiState.value.youtubeStartQualityMode != YouTubeStartQualityMode.AUTO_480_TO_720) return
        smoothUpgradeJob = managerScope.launch {
            while (isActive) {
                delay(1_500L)
                val active = _uiState.value.activeMedia as? ActiveMedia.YouTube ?: break
                if (userLockedQualityForCurrentVideo) break
                val curOpt = active.options.getOrNull(active.selectedIndex) ?: break
                if (curOpt.isHls || curOpt.height >= targetHeight) break
                val targetIdx = active.options.indexOfFirst { it.height in (curOpt.height + 1)..targetHeight }
                if (targetIdx < 0) break

                val bufferedAheadMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                if (player.isPlaying && player.currentPosition >= 12_000L && bufferedAheadMs >= 18_000L) {
                    applyQualitySwitch(targetIdx, isUserChoice = false)
                    break
                }
            }
        }
    }

    fun selectYouTubeQuality(index: Int) {
        applyQualitySwitch(index, isUserChoice = true)
    }

    private fun applyQualitySwitch(index: Int, isUserChoice: Boolean) {
        val current = _uiState.value.activeMedia as? ActiveMedia.YouTube ?: return
        if (index !in current.options.indices || index == current.selectedIndex) return
        triedOptionIndicesForCurrentVideo.add(index)
        if (isUserChoice) {
            userLockedQualityForCurrentVideo = true
            smoothUpgradeJob?.cancel()
        }
        val chosen = current.options[index]
        val maxW = if (chosen.height > 720) 1920 else 1280
        val maxH = chosen.height.coerceAtLeast(360)
        resetAdaptiveTrackConstraint(maxW, maxH)
        val resumePos = if (current.video.isLive || chosen.isHls) 0L else player.currentPosition.coerceAtLeast(0L)
        playYouTubeAtIndex(
            video = current.video,
            options = current.options,
            index = index,
            audioTracks = current.audioTracks,
            audioIndex = current.selectedAudioIndex,
            relatedVideos = current.relatedVideos,
            seekPositionMs = resumePos
        )
    }

    fun selectYouTubeAudioTrack(audioIndex: Int) {
        val current = _uiState.value.activeMedia as? ActiveMedia.YouTube ?: return
        if (audioIndex !in current.audioTracks.indices || audioIndex == current.selectedAudioIndex) return
        val curOpt = current.options.getOrNull(current.selectedIndex)
        val targetQualityIdx = if (curOpt != null && !curOpt.isHls && curOpt.audioUrl != null) {
            current.selectedIndex
        } else {
            current.options.indexOfFirst { !it.isHls && it.audioUrl != null && it.height <= (curOpt?.height ?: 720) }
                .takeIf { it >= 0 }
                ?: current.options.indexOfFirst { !it.isHls && it.audioUrl != null }.takeIf { it >= 0 }
                ?: current.selectedIndex
        }
        val chosen = current.options[targetQualityIdx]
        val maxW = if (chosen.height > 720) 1920 else 1280
        val maxH = chosen.height.coerceAtLeast(360)
        resetAdaptiveTrackConstraint(maxW, maxH)
        val resumePos = if (current.video.isLive || chosen.isHls) 0L else player.currentPosition.coerceAtLeast(0L)
        playYouTubeAtIndex(
            video = current.video,
            options = current.options,
            index = targetQualityIdx,
            audioTracks = current.audioTracks,
            audioIndex = audioIndex,
            relatedVideos = current.relatedVideos,
            seekPositionMs = resumePos
        )
    }

    private fun resetAdaptiveTrackConstraint(maxWidth: Int, maxHeight: Int) {
        adaptiveFallbackStep = 0
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
                .setMaxVideoSize(maxWidth, maxHeight)
                .setExceedVideoConstraintsIfNecessary(true)
        )
    }

    @OptIn(UnstableApi::class)
    private fun playYouTubeAtIndex(
        video: YouTubeVideoItem,
        options: List<YouTubeStreamOption>,
        index: Int,
        audioTracks: List<YouTubeAudioTrack>,
        audioIndex: Int,
        relatedVideos: List<YouTubeVideoItem>,
        seekPositionMs: Long,
        isOffline: Boolean = (_uiState.value.activeMedia as? ActiveMedia.YouTube)?.isOffline == true
    ) {
        stopInternal()
        val chosen = options[index]
        val resolvedAudioUrl = audioTracks.getOrNull(audioIndex)?.audioUrl ?: chosen.audioUrl
        val isLocalUri = isOffline || chosen.videoUrl.startsWith("file://")
        _uiState.update {
            it.copy(
                activeMedia = ActiveMedia.YouTube(
                    video = video,
                    options = options,
                    selectedIndex = index,
                    audioTracks = audioTracks,
                    selectedAudioIndex = audioIndex,
                    relatedVideos = relatedVideos,
                    isOffline = isLocalUri
                ),
                isBuffering = true,
                errorMessage = null
            )
        }

        val preferredUa = YouTubeRepository.userAgentForClient(currentSourceClient, chosen.videoUrl)
        val mediaSource = when {
            isLocalUri -> {
                val localFactory = DefaultDataSource.Factory(appContext)
                ProgressiveMediaSource.Factory(localFactory)
                    .createMediaSource(MediaItem.fromUri(chosen.videoUrl))
            }
            chosen.isHls -> {
                val hlsFactory = DefaultHttpDataSource.Factory()
                    .setUserAgent(preferredUa)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(15_000)
                val itemBuilder = MediaItem.Builder()
                    .setUri(chosen.videoUrl)
                if (video.isLive) {
                    itemBuilder.setLiveConfiguration(
                        MediaItem.LiveConfiguration.Builder()
                            .setTargetOffsetMs(10_000L)
                            .setMinPlaybackSpeed(1.0f)
                            .setMaxPlaybackSpeed(1.0f)
                            .build()
                    )
                }
                HlsMediaSource.Factory(hlsFactory)
                    .setAllowChunklessPreparation(false)
                    .setTimestampAdjusterInitializationTimeoutMs(30_000L)
                    .setLoadErrorHandlingPolicy(streamLoadErrorHandlingPolicy)
                    .createMediaSource(itemBuilder.build())
            }
            resolvedAudioUrl != null -> {
                val videoFactory = createHttpDataSourceFactory(
                    allowChunking = true,
                    preferredUserAgent = preferredUa
                )
                val audioFactory = createHttpDataSourceFactory(
                    allowChunking = true,
                    preferredUserAgent = preferredUa.ifBlank { YouTubeRepository.userAgentForStreamUrl(resolvedAudioUrl) }
                )
                val videoSource = ProgressiveMediaSource.Factory(videoFactory)
                    .setLoadErrorHandlingPolicy(streamLoadErrorHandlingPolicy)
                    .createMediaSource(MediaItem.fromUri(chosen.videoUrl))
                val audioSource = ProgressiveMediaSource.Factory(audioFactory)
                    .setLoadErrorHandlingPolicy(streamLoadErrorHandlingPolicy)
                    .createMediaSource(MediaItem.fromUri(resolvedAudioUrl))
                MergingMediaSource(videoSource, audioSource)
            }
            else -> {
                val videoFactory = createHttpDataSourceFactory(
                    allowChunking = true,
                    preferredUserAgent = preferredUa
                )
                ProgressiveMediaSource.Factory(videoFactory)
                    .setLoadErrorHandlingPolicy(streamLoadErrorHandlingPolicy)
                    .createMediaSource(MediaItem.fromUri(chosen.videoUrl))
            }
        }

        player.setMediaSource(mediaSource)
        val effectiveSpeed = if (video.isLive) 1.0f else _uiState.value.playbackSpeed
        if (video.isLive && _uiState.value.playbackSpeed != 1.0f) {
            _uiState.update { it.copy(playbackSpeed = 1.0f) }
        }
        player.setPlaybackSpeed(effectiveSpeed)
        player.prepare()
        if (seekPositionMs > 0L && !video.isLive) {
            player.seekTo(seekPositionMs)
        }
        player.playWhenReady = true
        startLiveWatchdog(video.url)
    }

    private fun startLiveWatchdog(videoUrl: String) {
        liveWatchdogJob?.cancel()
        liveWatchdogJob = managerScope.launch {
            var lastPosMs = -1L
            var stagnantSinceMs = 0L
            var liveEdgeNudged = false
            while (isActive) {
                delay(2_000L)
                val yt = _uiState.value.activeMedia as? ActiveMedia.YouTube ?: break
                if (yt.video.url != videoUrl) break
                val isPlayingIntent = player.playWhenReady
                val state = player.playbackState
                val curPos = player.currentPosition

                if (!isPlayingIntent || state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
                    stagnantSinceMs = 0L
                    lastPosMs = curPos
                    continue
                }

                if (player.isPlaying && curPos != lastPosMs) {
                    lastPosMs = curPos
                    stagnantSinceMs = 0L
                    liveEdgeNudged = false
                    continue
                }

                // Stuck buffering or stalled without advancing playback position
                val now = System.currentTimeMillis()
                if (stagnantSinceMs == 0L) {
                    stagnantSinceMs = now
                    lastPosMs = curPos
                    continue
                }
                val stuckDuration = now - stagnantSinceMs
                if (yt.video.isLive) {
                    if (stuckDuration >= 9_000L && !liveEdgeNudged) {
                        liveEdgeNudged = true
                        player.seekToDefaultPosition()
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.playWhenReady = true
                    } else if (stuckDuration >= 18_000L && recoveryAttemptsInBurst < MAX_RECOVERY_ATTEMPTS_PER_BURST) {
                        triggerRemoteYouTubeRecovery(yt.video, 0L)
                        break
                    }
                } else {
                    if (state == Player.STATE_BUFFERING &&
                        stuckDuration >= 15_000L &&
                        recoveryAttemptsInBurst < MAX_RECOVERY_ATTEMPTS_PER_BURST
                    ) {
                        triggerRemoteYouTubeRecovery(yt.video, curPos.coerceAtLeast(0L))
                        break
                    }
                }
            }
        }
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun seekRelative(deltaMs: Long) {
        val duration = player.duration
        val target = (player.currentPosition + deltaMs).coerceAtLeast(0L)
        val clamped = if (duration > 0L) target.coerceAtMost(duration) else target
        player.seekTo(clamped)
    }

    fun skipYouTubePrevious() {
        _youTubeSkipEvents.tryEmit(-1)
    }

    fun skipYouTubeNext() {
        _youTubeSkipEvents.tryEmit(1)
    }

    fun setPlaybackSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun setPopupActive(active: Boolean) {
        _uiState.update { it.copy(isPopupActive = active) }
    }

    fun reportPlaybackError(message: String) {
        _uiState.update {
            it.copy(
                isBuffering = false,
                isPlaying = false,
                errorMessage = message
            )
        }
    }

    fun stopAndClear() {
        clearWatchSession()
        stopInternal()
        player.setPlaybackSpeed(1.0f)
        _uiState.update {
            it.copy(
                activeMedia = null,
                isPlaying = false,
                isBuffering = false,
                playbackSpeed = 1.0f,
                errorMessage = null
            )
        }
    }

    fun setAudioGainDb(gainDb: Int) {
        val clamped = gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        audioPrefs.edit().putInt(KEY_AUDIO_GAIN_DB, clamped).apply()
        _uiState.update { it.copy(audioGainDb = clamped) }
        applyAudioGainInternal(clamped)
    }

    fun stepAudioGainDb(deltaDb: Int) {
        setAudioGainDb(_uiState.value.audioGainDb + deltaDb)
    }

    fun refreshSystemVolumeState() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val pct = ((cur * 100f) / max).toInt().coerceIn(0, 100)
        if (audioManager.isVolumeFixed) {
            detectedVolumeFixed = true
        }
        _uiState.update {
            it.copy(
                systemVolumePercent = pct,
                isSystemVolumeFixed = detectedVolumeFixed
            )
        }
    }

    fun setSystemVolumePercent(percent: Int) {
        applySystemVolumePercent(percent.coerceIn(0, 100))
    }

    fun stepSystemVolumePercent(deltaPercent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curBefore = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val step = kotlin.math.ceil(max * (kotlin.math.abs(deltaPercent) / 100f)).toInt().coerceAtLeast(1)
        val targetVol = if (deltaPercent >= 0) (curBefore + step).coerceAtMost(max) else (curBefore - step).coerceAtLeast(0)
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
        }
        val curAfter = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        if (audioManager.isVolumeFixed || (targetVol != curBefore && curAfter == curBefore)) {
            detectedVolumeFixed = true
        } else if (curAfter != curBefore) {
            detectedVolumeFixed = false
        }
        refreshSystemVolumeState()
    }

    fun setAutoSystemVolume(enabled: Boolean, targetPercent: Int? = null) {
        val pct = (targetPercent ?: _uiState.value.targetSystemVolumePercent).coerceIn(10, 100)
        audioPrefs.edit()
            .putBoolean(KEY_AUTO_SYS_VOL_ENABLED, enabled)
            .putInt(KEY_AUTO_SYS_VOL_PERCENT, pct)
            .apply()
        _uiState.update {
            it.copy(
                autoSystemVolumeEnabled = enabled,
                targetSystemVolumePercent = pct
            )
        }
        if (enabled && targetPercent == null) {
            applySystemVolumePercent(pct)
        }
    }

    private fun applySystemVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curBefore = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val targetVol = kotlin.math.round((clamped / 100f) * max).toInt().coerceIn(0, max)
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
        }
        val curAfter = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        if (audioManager.isVolumeFixed || (targetVol != curBefore && curAfter == curBefore)) {
            detectedVolumeFixed = true
        } else if (curAfter != curBefore) {
            detectedVolumeFixed = false
        }
        refreshSystemVolumeState()
    }

    private fun applyAudioGainInternal(gainDb: Int) {
        player.volume = 1.0f
        gainAudioProcessor.setGainDb(gainDb)
    }

    private fun onYouTubePlayingStartedOrResumed() {
        val video = activeWatchVideo ?: (_uiState.value.activeMedia as? ActiveMedia.YouTube)?.video ?: return
        val curSec = (player.currentPosition.coerceAtLeast(0L) / 1000L)
        if (!hasNotifiedWatchStart) {
            hasNotifiedWatchStart = true
            lastReportedWatchSec = curSec
            _youTubeWatchEvents.tryEmit(YouTubeWatchEvent.Started(video, activeWatchTracking))
        }
        watchHeartbeatJob?.cancel()
        watchHeartbeatJob = managerScope.launch {
            while (isActive) {
                delay(15_000L)
                if (!player.isPlaying) break
                val nowSec = (player.currentPosition.coerceAtLeast(0L) / 1000L)
                if (nowSec > lastReportedWatchSec) {
                    val startSec = lastReportedWatchSec
                    lastReportedWatchSec = nowSec
                    _youTubeWatchEvents.tryEmit(
                        YouTubeWatchEvent.Progress(
                            video = video,
                            tracking = activeWatchTracking,
                            startSec = startSec,
                            endSec = nowSec,
                            state = "playing",
                            isFinal = false
                        )
                    )
                }
            }
        }
        localPositionJob?.cancel()
        localPositionJob = managerScope.launch {
            while (isActive) {
                delay(4_000L)
                if (!player.isPlaying) break
                emitLocalPositionSnapshot()
            }
        }
    }

    private fun emitLocalPositionSnapshot() {
        val yt = _uiState.value.activeMedia as? ActiveMedia.YouTube
        val video = yt?.video ?: activeWatchVideo ?: return
        if (video.isLive) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it > 0L } ?: (video.durationSeconds * 1000L)
        if (pos >= 4_000L || (dur > 20_000L && pos >= dur - 12_000L)) {
            _youTubeWatchEvents.tryEmit(
                YouTubeWatchEvent.PositionSnapshot(
                    video = video,
                    positionMs = pos,
                    durationMs = dur.coerceAtLeast(0L)
                )
            )
        }
    }

    private fun flushWatchProgress(state: String, isFinal: Boolean) {
        if (!hasNotifiedWatchStart) return
        val video = activeWatchVideo ?: return
        val nowSec = (player.currentPosition.coerceAtLeast(0L) / 1000L)
        if (nowSec > lastReportedWatchSec || isFinal) {
            val startSec = lastReportedWatchSec.coerceAtMost(nowSec)
            lastReportedWatchSec = nowSec
            _youTubeWatchEvents.tryEmit(
                YouTubeWatchEvent.Progress(
                    video = video,
                    tracking = activeWatchTracking,
                    startSec = startSec,
                    endSec = nowSec,
                    state = state,
                    isFinal = isFinal
                )
            )
        }
    }

    private fun clearWatchSession() {
        watchHeartbeatJob?.cancel()
        watchHeartbeatJob = null
        localPositionJob?.cancel()
        localPositionJob = null
        emitLocalPositionSnapshot()
        flushWatchProgress(state = "paused", isFinal = true)
        activeWatchVideo = null
        activeWatchTracking = null
        hasNotifiedWatchStart = false
        lastReportedWatchSec = 0L
    }

    private fun stopInternal() {
        smoothUpgradeJob?.cancel()
        liveWatchdogJob?.cancel()
        liveWatchdogJob = null
        recoveryResetJob?.cancel()
        recoveryResetJob = null
        player.playWhenReady = false
        player.stop()
        player.clearMediaItems()
    }

    companion object {
        const val MIN_GAIN_DB = -24
        const val MAX_GAIN_DB = 30
        private const val MAX_RECOVERY_ATTEMPTS_PER_BURST = 3
        private val NON_RETRYABLE_HTTP_CODES = setOf(403, 404, 405, 410, 416)
        private const val KEY_AUDIO_GAIN_DB = "audio_gain_db"
        private const val KEY_AUTO_SYS_VOL_ENABLED = "auto_system_vol_enabled"
        private const val KEY_AUTO_SYS_VOL_PERCENT = "auto_system_vol_percent"
        private const val KEY_YT_START_QUALITY_MODE = "yt_start_quality_mode_v2"
        private const val KEY_YT_REPEAT_MODE = "yt_repeat_mode_v1"
    }
}

@OptIn(UnstableApi::class)
private class OkHttpStreamDataSource(
    private val client: OkHttpClient,
    private val userAgent: String,
    private val allowChunking: Boolean = true
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentSpec: DataSpec? = null
    private var currentUri: Uri? = null
    private var response: Response? = null
    private var responseStream: InputStream? = null
    private var currentOffset: Long = 0L
    private var requestedEnd: Long = -1L
    private var totalResourceLength: Long = -1L
    private var bytesRemainingInChunk: Long = 0L
    private var chunkedActive: Boolean = false
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        currentSpec = dataSpec
        currentUri = dataSpec.uri
        currentOffset = dataSpec.position
        requestedEnd = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.position + dataSpec.length
        } else {
            -1L
        }
        totalResourceLength = -1L

        val host = dataSpec.uri.host.orEmpty()
        val urlStr = dataSpec.uri.toString()
        val isLiveOrHlsUrl = urlStr.contains(".m3u8", ignoreCase = true) ||
            urlStr.contains("source=yt_live_broadcast", ignoreCase = true) ||
            urlStr.contains("playlist_type=LIVE", ignoreCase = true) ||
            urlStr.contains("/sq/", ignoreCase = true) ||
            urlStr.contains("/manifest/", ignoreCase = true)
        chunkedActive = allowChunking &&
            !isLiveOrHlsUrl &&
            host.contains("googlevideo.com", ignoreCase = true) &&
            urlStr.contains("videoplayback", ignoreCase = true)

        openChunk(dataSpec, isInitialOpen = true)
        opened = true
        transferStarted(dataSpec)

        return when {
            requestedEnd > 0L -> (requestedEnd - dataSpec.position).coerceAtLeast(0L)
            totalResourceLength > 0L -> (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
            else -> bytesRemainingInChunk
        }
    }

    private fun openChunk(dataSpec: DataSpec, isInitialOpen: Boolean): Boolean {
        closeCurrentResponseOnly()
        val uriStr = (currentUri ?: dataSpec.uri).toString()
        val effectiveUa = userAgent.ifBlank { YouTubeRepository.userAgentForStreamUrl(uriStr) }
        val reqBuilder = Request.Builder()
            .url(uriStr)
            .header("User-Agent", effectiveUa)

        if (chunkedActive) {
            val chunkSize = if (isInitialOpen && currentOffset == 0L) {
                YOUTUBE_INITIAL_CHUNK_SIZE
            } else {
                YOUTUBE_CHUNK_SIZE
            }
            var chunkEnd = currentOffset + chunkSize - 1L
            if (requestedEnd > 0L) {
                chunkEnd = minOf(chunkEnd, requestedEnd - 1L)
            }
            if (totalResourceLength > 0L) {
                chunkEnd = minOf(chunkEnd, totalResourceLength - 1L)
            }
            if (chunkEnd < currentOffset) {
                return false
            }
            reqBuilder.header("Range", "bytes=$currentOffset-$chunkEnd")
        } else if (currentOffset > 0L || requestedEnd > 0L) {
            val endStr = if (requestedEnd > 0L) (requestedEnd - 1L).toString() else ""
            reqBuilder.header("Range", "bytes=$currentOffset-$endStr")
        }

        val resp = try {
            client.newCall(reqBuilder.build()).execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }
        response = resp
        currentUri = Uri.parse(resp.request.url.toString())

        if (!isInitialOpen && resp.code == 416) {
            closeCurrentResponseOnly()
            return false
        }

        if (!resp.isSuccessful || resp.code == 204 || resp.code == 205) {
            val headers = resp.headers.toMultimap()
            val code = resp.code
            val msg = resp.message
            closeCurrentResponseOnly()
            throw HttpDataSource.InvalidResponseCodeException(
                code,
                msg,
                null,
                headers,
                dataSpec,
                ByteArray(0)
            )
        }

        val body = resp.body
        if (body == null) {
            closeCurrentResponseOnly()
            throw HttpDataSource.HttpDataSourceException(
                "Empty response body",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        if (resp.code == 206) {
            parseTotalFromContentRange(resp.header("Content-Range"))?.let { total ->
                totalResourceLength = total
            }
        } else if (chunkedActive) {
            // Server ignored Range and returned full 200 OK
            chunkedActive = false
        }

        responseStream = body.byteStream()
        val contentLength = body.contentLength()
        bytesRemainingInChunk = when {
            !chunkedActive && requestedEnd > 0L -> (requestedEnd - currentOffset).coerceAtLeast(0L)
            contentLength >= 0L -> contentLength
            else -> C.LENGTH_UNSET.toLong()
        }
        return true
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.indexOf('/')
        if (slash < 0 || slash + 1 >= header.length) return null
        return header.substring(slash + 1).trim().toLongOrNull()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val spec = currentSpec ?: return C.RESULT_END_OF_INPUT

        while (true) {
            if (bytesRemainingInChunk == 0L) {
                if (!advanceNextChunkIfAvailable(spec)) {
                    return C.RESULT_END_OF_INPUT
                }
            }
            val stream = responseStream ?: return C.RESULT_END_OF_INPUT
            val toRead = if (bytesRemainingInChunk == C.LENGTH_UNSET.toLong()) {
                length
            } else {
                minOf(length.toLong(), bytesRemainingInChunk).toInt()
            }
            val readCount = try {
                stream.read(buffer, offset, toRead)
            } catch (e: IOException) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    spec,
                    HttpDataSource.HttpDataSourceException.TYPE_READ
                )
            }

            if (readCount == -1) {
                if (!advanceNextChunkIfAvailable(spec)) {
                    return C.RESULT_END_OF_INPUT
                }
                continue
            }

            currentOffset += readCount.toLong()
            if (bytesRemainingInChunk != C.LENGTH_UNSET.toLong()) {
                bytesRemainingInChunk -= readCount.toLong()
            }
            bytesTransferred(readCount)
            return readCount
        }
    }

    private fun advanceNextChunkIfAvailable(spec: DataSpec): Boolean {
        if (!chunkedActive) return false
        if (totalResourceLength > 0L && currentOffset >= totalResourceLength) return false
        if (requestedEnd > 0L && currentOffset >= requestedEnd) return false
        return openChunk(spec, isInitialOpen = false)
    }

    override fun getUri(): Uri? = currentUri

    private fun closeCurrentResponseOnly() {
        try {
            responseStream?.close()
        } catch (_: Throwable) {
        } finally {
            responseStream = null
            try {
                response?.close()
            } catch (_: Throwable) {
            } finally {
                response = null
            }
        }
    }

    override fun close() {
        currentUri = null
        currentSpec = null
        closeCurrentResponseOnly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    companion object {
        private const val YOUTUBE_INITIAL_CHUNK_SIZE = 256L * 1024L
        private const val YOUTUBE_CHUNK_SIZE = 1536L * 1024L
    }
}
