package com.jaecoo.media.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit

class YouTubeRepository(
    context: Context,
    private val authManager: SmartTubeAuthManager
) {
    private val ytPrefs = context.applicationContext.getSharedPreferences("youtube_prefs", Context.MODE_PRIVATE)
    private val localHistoryLock = Any()
    private val watchProgressLock = Any()
    private val _watchProgressMap = MutableStateFlow<Map<String, WatchProgressEntry>>(emptyMap())
    val watchProgressMap: StateFlow<Map<String, WatchProgressEntry>> = _watchProgressMap.asStateFlow()
    private val visionOsVisitorLock = Any()

    init {
        _watchProgressMap.value = loadWatchProgressMapLocked()
    }
    @Volatile
    private var visionOsVisitorData: String? = null
    @Volatile
    private var lastIpBotBlockAtMs: Long = 0L
    private val random = SecureRandom()

    private val client = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val probeDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 16
    }

    private val probeClient = OkHttpClient.Builder()
        .dispatcher(probeDispatcher)
        .connectionPool(ConnectionPool(16, 2, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadFeed(tab: YouTubeFeedTab): Result<List<YouTubeVideoItem>> =
        loadFeedPaged(tab).map { it.items }

    suspend fun loadFeedPaged(
        tab: YouTubeFeedTab,
        subCategory: YouTubeSubCategory? = null
    ): Result<YouTubePagedResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (subCategory != null &&
                    subCategory.mode == YouTubeSubFilterMode.SEARCH_QUERY &&
                    !subCategory.query.isNullOrBlank()
                ) {
                    return@runCatching searchPaged(subCategory.query).getOrThrow()
                }

                val token = authManager.getValidAccessToken()
                if (tab.requiresAuth && token.isNullOrBlank()) {
                    error("กรุณาเข้าสู่ระบบบัญชี Google ก่อนเพื่อดู${tab.label}")
                }
                val visitorData = authManager.getVisitorData()

                if (tab == YouTubeFeedTab.HISTORY) {
                    val localItems = loadLocalWatchHistory()
                    val remoteResult = if (!token.isNullOrBlank()) {
                        runCatching {
                            fetchBrowsePaged(
                                browseId = tab.browseId,
                                params = null,
                                accessToken = token,
                                visitorData = visitorData
                            )
                        }.getOrDefault(YouTubePagedResult(emptyList()))
                    } else {
                        YouTubePagedResult(emptyList())
                    }
                    val merged = (localItems + remoteResult.items).distinctBy {
                        extractVideoId(it.url) ?: it.url
                    }
                    return@runCatching YouTubePagedResult(
                        items = merged,
                        continuationToken = remoteResult.continuationToken,
                        continuationIsSearch = false
                    )
                }

                var result = if (tab == YouTubeFeedTab.KIDS || tab == YouTubeFeedTab.HOME) {
                    // InnerTube TV may reject "default" or "FEtopics_kids" with HTTP 400 on some sessions;
                    // fall back cleanly to FEwhat_to_watch / FEtrending / search feeds instead of failing.
                    runCatching {
                        fetchBrowsePaged(
                            browseId = tab.browseId,
                            params = null,
                            accessToken = token,
                            visitorData = visitorData
                        )
                    }.getOrDefault(YouTubePagedResult(emptyList()))
                } else {
                    fetchBrowsePaged(
                        browseId = tab.browseId,
                        params = null,
                        accessToken = token,
                        visitorData = visitorData
                    )
                }

                // Fallback for Home if "default" failed or returned empty
                if (result.items.isEmpty() && tab == YouTubeFeedTab.HOME) {
                    result = runCatching {
                        fetchBrowsePaged(
                            browseId = "FEwhat_to_watch",
                            params = null,
                            accessToken = token,
                            visitorData = visitorData
                        )
                    }.getOrDefault(YouTubePagedResult(emptyList()))
                }
                if (result.items.isEmpty() && tab == YouTubeFeedTab.HOME) {
                    result = runCatching {
                        fetchBrowsePaged(
                            browseId = "FEtrending",
                            params = "6gQJRkVleHBsb3Jl",
                            accessToken = token,
                            visitorData = visitorData
                        )
                    }.getOrDefault(YouTubePagedResult(emptyList()))
                }
                if (result.items.isEmpty() && tab == YouTubeFeedTab.KIDS) {
                    result = runCatching {
                        fetchBrowsePaged(
                            browseId = "FEkids",
                            params = null,
                            accessToken = token,
                            visitorData = visitorData
                        )
                    }.getOrDefault(YouTubePagedResult(emptyList()))
                    if (result.items.isEmpty()) {
                        val kidsThai = searchPaged("การ์ตูนเด็ก พากย์ไทย นิทาน เพลงเด็ก").getOrDefault(YouTubePagedResult(emptyList()))
                        val kidsMore = if (kidsThai.items.size < 40) {
                            searchPaged("การ์ตูนสำหรับเด็ก").getOrDefault(YouTubePagedResult(emptyList()))
                        } else {
                            YouTubePagedResult(emptyList())
                        }
                        result = YouTubePagedResult(
                            items = (kidsThai.items + kidsMore.items).distinctBy { it.url },
                            continuationToken = kidsThai.continuationToken ?: kidsMore.continuationToken,
                            continuationIsSearch = true
                        )
                    }
                }

                // Prefetch up to ~120 items (6 full pages) so pages 1..6 appear immediately without 2-3 item continuations
                if (result.items.size < INITIAL_PREFETCH_TARGET && !result.continuationToken.isNullOrBlank()) {
                    result = collectAtLeast(
                        initial = result,
                        targetCount = INITIAL_PREFETCH_TARGET,
                        accessToken = token,
                        visitorData = visitorData,
                        maxHops = 8
                    )
                }

                // If browse feed dried up early (< 60 items), top up Home/Topics cleanly
                if (result.items.size < 60 && tab == YouTubeFeedTab.HOME) {
                    val trendingExtra = runCatching {
                        searchPaged("วิดีโอยอดนิยม ประเทศไทย ล่าสุด").getOrNull()
                    }.getOrNull()
                    if (trendingExtra != null && trendingExtra.items.isNotEmpty()) {
                        result = YouTubePagedResult(
                            items = (result.items + trendingExtra.items).distinctBy { it.url },
                            continuationToken = result.continuationToken ?: trendingExtra.continuationToken,
                            continuationIsSearch = result.continuationToken == null && trendingExtra.continuationIsSearch
                        )
                    }
                }

                if (tab == YouTubeFeedTab.SUBSCRIPTIONS && subCategory != null) {
                    val filtered = when (subCategory.mode) {
                        YouTubeSubFilterMode.SUB_TODAY -> {
                            val todayItems = result.items.filter { item ->
                                val meta = item.subtitleMeta.lowercase(Locale.ROOT)
                                meta.contains("ชม.") ||
                                    meta.contains("ชั่วโมง") ||
                                    meta.contains("นาที") ||
                                    meta.contains("วินาที") ||
                                    meta.contains("กำลังดู") ||
                                    meta.contains("ดูอยู่") ||
                                    meta.contains("วันนี้") ||
                                    meta.contains("1 วัน") ||
                                    meta.contains("sec") ||
                                    meta.contains("min") ||
                                    meta.contains("hour") ||
                                    meta.contains("today") ||
                                    meta.contains("1 day") ||
                                    meta.contains("yesterday") ||
                                    item.isLive
                            }
                            todayItems.ifEmpty { result.items.take(20) }
                        }
                        YouTubeSubFilterMode.SUB_LIVE -> result.items.filter {
                            it.isLive || it.durationText.equals("LIVE", ignoreCase = true)
                        }
                        YouTubeSubFilterMode.SUB_LONG -> result.items.filter {
                            !it.isLive && it.durationSeconds >= 900L
                        }
                        YouTubeSubFilterMode.SUB_SHORTS -> result.items.filter {
                            it.durationText.equals("Shorts", ignoreCase = true) ||
                                (it.durationSeconds in 1L..180L)
                        }
                        else -> result.items
                    }
                    result = result.copy(items = filtered, continuationToken = null)
                }

                result
            }
        }

    suspend fun loadSubscribedChannels(): Result<List<YouTubeChannelItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = authManager.getValidAccessToken()
                if (token.isNullOrBlank()) {
                    error("กรุณาเข้าสู่ระบบบัญชี Google ก่อนเพื่อดูช่องที่ติดตามอยู่")
                }
                val visitorData = authManager.getVisitorData()
                val collected = linkedMapOf<String, YouTubeChannelItem>()

                fun mergeChannels(list: List<YouTubeChannelItem>) {
                    list.forEach { ch ->
                        val prev = collected[ch.channelId]
                        if (prev == null) {
                            collected[ch.channelId] = ch
                        } else {
                            collected[ch.channelId] = prev.copy(
                                title = prev.title.ifBlank { ch.title },
                                thumbnailUrl = prev.thumbnailUrl ?: ch.thumbnailUrl,
                                subscriberText = prev.subscriberText.ifBlank { ch.subscriberText }
                            )
                        }
                    }
                }

                // 1) Merge /youtubei/v1/guide (contains subscribed channel thumbnails directly)
                runCatching {
                    val payload = buildTvContextJson(isGuest = false, visitorData = visitorData)
                    val json = postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/guide?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = token
                    )
                    mergeChannels(extractChannelsFromJson(json))
                }

                // 2) Merge FEchannels browse endpoint (TV client)
                runCatching {
                    val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                        put("browseId", "FEchannels")
                    }
                    val json = postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = token
                    )
                    mergeChannels(extractChannelsFromJson(json))
                }

                // 3) Fallback: extract unique channels & channel avatars from FEsubscriptions
                if (collected.isEmpty() || collected.values.any { it.thumbnailUrl == null }) {
                    runCatching {
                        val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                            put("browseId", "FEsubscriptions")
                        }
                        val json = postInnerTube(
                            url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                            payload = payload,
                            accessToken = token
                        )
                        mergeChannels(extractChannelsFromJson(json))
                    }
                }

                // 4) Fetch missing channel avatars from channel headers for up to 24 channels cleanly
                val missing = collected.values.filter { it.thumbnailUrl == null }.take(24)
                missing.forEach { ch ->
                    runCatching {
                        val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                            put("browseId", ch.channelId)
                        }
                        val json = postInnerTube(
                            url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                            payload = payload,
                            accessToken = token
                        )
                        val avatar = extractChannelHeaderAvatar(json)
                        if (!avatar.isNullOrBlank()) {
                            collected[ch.channelId] = ch.copy(thumbnailUrl = avatar)
                        }
                    }
                }

                collected.values.sortedBy { it.title.lowercase() }
            }
        }

    suspend fun loadChannelVideos(channelId: String, channelTitle: String): Result<List<YouTubeVideoItem>> =
        loadChannelVideosPaged(channelId, channelTitle).map { it.items }

    suspend fun loadChannelVideosPaged(channelId: String, channelTitle: String): Result<YouTubePagedResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                var result = if (channelId.isNotBlank()) {
                    runCatching {
                        fetchBrowsePaged(
                            browseId = channelId,
                            params = null,
                            accessToken = token,
                            visitorData = visitorData
                        )
                    }.getOrDefault(YouTubePagedResult(emptyList()))
                } else {
                    YouTubePagedResult(emptyList())
                }

                if (result.items.size < INITIAL_PREFETCH_TARGET && !result.continuationToken.isNullOrBlank()) {
                    result = collectAtLeast(
                        initial = result,
                        targetCount = INITIAL_PREFETCH_TARGET,
                        accessToken = token,
                        visitorData = visitorData,
                        maxHops = 6
                    )
                }

                if (result.items.isEmpty() && channelTitle.isNotBlank()) {
                    result = searchPaged(channelTitle).getOrDefault(YouTubePagedResult(emptyList()))
                }
                result
            }
        }

    suspend fun search(query: String): Result<List<YouTubeVideoItem>> =
        searchPaged(query).map { it.items }

    suspend fun searchPaged(query: String): Result<YouTubePagedResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = query.trim()
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    val info = StreamInfo.getInfo(ServiceList.YouTube, trimmed)
                    return@runCatching YouTubePagedResult(
                        items = listOf(
                            YouTubeVideoItem(
                                url = info.url,
                                title = info.name,
                                channelName = info.uploaderName ?: "YouTube",
                                thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url,
                                durationSeconds = info.duration,
                                viewCount = info.viewCount,
                                isLive = info.streamType == StreamType.LIVE_STREAM ||
                                    info.streamType == StreamType.AUDIO_LIVE_STREAM,
                                channelId = extractChannelIdFromUrl(info.uploaderUrl)
                            )
                        )
                    )
                }

                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                val innerTubeResult = runCatching {
                    val payload = buildTvContextJson(token == null, visitorData).apply {
                        put("query", trimmed)
                    }

                    val json = postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/search?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = token
                    )
                    extractPagedFromJson(json, continuationIsSearch = true)
                }.getOrNull()

                if (innerTubeResult != null && innerTubeResult.items.isNotEmpty()) {
                    val prefetched = if (innerTubeResult.items.size < INITIAL_PREFETCH_TARGET &&
                        !innerTubeResult.continuationToken.isNullOrBlank()
                    ) {
                        collectAtLeast(
                            initial = innerTubeResult,
                            targetCount = INITIAL_PREFETCH_TARGET,
                            accessToken = token,
                            visitorData = visitorData,
                            maxHops = 6
                        )
                    } else {
                        innerTubeResult
                    }
                    return@runCatching prefetched
                }

                // Fallback to NewPipeExtractor Web search if TV InnerTube returns empty
                val queryHandler = ServiceList.YouTube.searchQHFactory.fromQuery(trimmed)
                val searchInfo = SearchInfo.getInfo(ServiceList.YouTube, queryHandler)
                YouTubePagedResult(
                    items = searchInfo.relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .map { mapStreamInfoItem(it) }
                )
            }
        }

    suspend fun loadMore(continuationToken: String, isSearch: Boolean): Result<YouTubePagedResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                collectAtLeast(
                    initial = YouTubePagedResult(
                        items = emptyList(),
                        continuationToken = continuationToken,
                        continuationIsSearch = isSearch
                    ),
                    targetCount = 40,
                    accessToken = token,
                    visitorData = visitorData,
                    maxHops = 6
                )
            }
        }

    private fun collectAtLeast(
        initial: YouTubePagedResult,
        targetCount: Int,
        accessToken: String?,
        visitorData: String?,
        maxHops: Int = 8
    ): YouTubePagedResult {
        val collected = linkedMapOf<String, YouTubeVideoItem>()
        initial.items.forEach { collected.putIfAbsent(it.url, it) }

        var nextToken = initial.continuationToken
        var hops = 0
        var emptyHops = 0

        while (collected.size < targetCount && !nextToken.isNullOrBlank() && hops < maxHops) {
            hops++
            val beforeSize = collected.size
            val nextPage = runCatching {
                val payload = buildTvContextJson(accessToken == null, visitorData).apply {
                    put("continuation", nextToken)
                }
                val endpoint = if (initial.continuationIsSearch) "search" else "browse"
                val json = postInnerTube(
                    url = "https://www.youtube.com/youtubei/v1/$endpoint?key=${SmartTubeAuthManager.API_KEY}",
                    payload = payload,
                    accessToken = accessToken
                )
                extractPagedFromJson(json, continuationIsSearch = initial.continuationIsSearch)
            }.getOrNull() ?: break

            nextPage.items.forEach { collected.putIfAbsent(it.url, it) }
            val added = collected.size - beforeSize
            val candidateToken = nextPage.continuationToken
            if (candidateToken == nextToken) {
                nextToken = null
                break
            }
            nextToken = candidateToken
            if (added == 0) {
                emptyHops++
                if (emptyHops >= 2) break
            } else {
                emptyHops = 0
            }
        }

        return YouTubePagedResult(
            items = collected.values.toList(),
            continuationToken = nextToken,
            continuationIsSearch = initial.continuationIsSearch
        )
    }

    private fun mapStreamInfoItem(item: StreamInfoItem): YouTubeVideoItem {
        val isLive = item.streamType == StreamType.LIVE_STREAM ||
            item.streamType == StreamType.AUDIO_LIVE_STREAM
        val durText = when {
            isLive -> "LIVE"
            item.isShortFormContent && item.duration <= 0 -> "Shorts"
            item.duration > 0 -> formatDurationSeconds(item.duration)
            else -> ""
        }
        val thumb = item.thumbnails.maxByOrNull { it.width }?.url
        val meta = listOfNotNull(
            item.textualUploadDate?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
        return YouTubeVideoItem(
            url = item.url,
            title = item.name,
            channelName = item.uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube",
            thumbnailUrl = thumb,
            durationSeconds = item.duration.coerceAtLeast(0L),
            viewCount = item.viewCount.coerceAtLeast(0L),
            isLive = isLive,
            durationText = durText,
            subtitleMeta = meta,
            channelId = extractChannelIdFromUrl(item.uploaderUrl)
        )
    }

    suspend fun extractStreams(
        videoUrl: String,
        bypassNewPipe: Boolean = false,
        preferredStartHeight: Int = 720,
        isLiveHint: Boolean = false,
        excludeClients: Set<String> = emptySet()
    ): Result<YouTubeExtractedStreams> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = extractVideoId(videoUrl)
                var itFallback: YouTubeExtractedStreams? = null
                var itErr: Throwable? = null

                if (videoId != null) {
                    val innerTubeAttempt = runCatching {
                        extractStreamsViaInnerTube(
                            videoId = videoId,
                            originalUrl = videoUrl,
                            preferredStartHeight = preferredStartHeight,
                            isLiveHint = isLiveHint,
                            excludeClients = excludeClients
                        )
                    }
                    itErr = innerTubeAttempt.exceptionOrNull()
                    val itStreams = innerTubeAttempt.getOrNull()
                    if (itStreams != null) {
                        val hasGoodStream = if (itStreams.video.isLive) {
                            itStreams.options.any { it.isHls }
                        } else {
                            itStreams.options.any { it.isHls || it.height >= 480 }
                        }
                        if (hasGoodStream || bypassNewPipe) {
                            return@runCatching itStreams
                        }
                        itFallback = itStreams
                    }
                }

                if (!bypassNewPipe) {
                    val npAttempt = runCatching { extractStreamsViaNewPipe(videoUrl) }
                    val npErr = npAttempt.exceptionOrNull()
                    val npStreams = npAttempt.getOrNull()
                    if (npStreams != null) {
                        val verifiedNp = filterPlayableOptions(
                            extracted = npStreams,
                            preferredStartHeight = preferredStartHeight,
                            sourceClient = "VISIONOS"
                        )?.copy(sourceClient = "VISIONOS")
                        if (verifiedNp != null) {
                            val hasGoodStream = if (verifiedNp.video.isLive) {
                                verifiedNp.options.any { it.isHls }
                            } else {
                                verifiedNp.options.any { it.isHls || it.height >= 480 }
                            }
                            if (hasGoodStream || itFallback == null) {
                                return@runCatching verifiedNp
                            }
                        }
                    }
                    if (itFallback != null) {
                        return@runCatching itFallback
                    }
                    val combinedMsg = listOfNotNull(itErr?.message, npErr?.message).joinToString(" | ")
                    if (combinedMsg.contains("LOGIN_REQUIRED", ignoreCase = true) ||
                        combinedMsg.contains("confirm that you're not a bot", ignoreCase = true)
                    ) {
                        error(
                            "YouTube บล็อกการดึงวิดีโอแบบไม่ส่งบัญชีชั่วคราวบน IP เน็ตนี้ (LOGIN_REQUIRED: Sign in to confirm that you're not a bot) " +
                                "— ลองปิด/เปิด Hotspot ใหม่เพื่อเปลี่ยน IP หรือรอสักครู่แล้วลองใหม่อีกครั้งครับ"
                        )
                    }
                    throw (itErr ?: npErr ?: IllegalStateException("ไม่พบสตรีมวิดีโอที่เล่นได้สำหรับคลิปนี้"))
                }

                if (itFallback != null) {
                    return@runCatching itFallback
                }
                val itMsg = itErr?.message.orEmpty()
                if (itMsg.contains("LOGIN_REQUIRED", ignoreCase = true) ||
                    itMsg.contains("confirm that you're not a bot", ignoreCase = true)
                ) {
                    error(
                        "YouTube บล็อกการดึงวิดีโอแบบไม่ส่งบัญชีชั่วคราวบน IP เน็ตนี้ (LOGIN_REQUIRED: Sign in to confirm that you're not a bot) " +
                            "— ลองปิด/เปิด Hotspot ใหม่เพื่อเปลี่ยน IP หรือรอสักครู่แล้วลองใหม่อีกครั้งครับ"
                    )
                }
                throw (itErr ?: IllegalStateException("ไม่พบสตรีมวิดีโอที่เล่นได้สำหรับคลิปนี้"))
            }
        }

    suspend fun loadRelatedVideos(videoUrl: String): List<YouTubeVideoItem> =
        withContext(Dispatchers.IO) {
            val videoId = extractVideoId(videoUrl) ?: return@withContext emptyList()
            val token = authManager.getValidAccessToken()
            val visitorData = authManager.getVisitorData()
            runCatching {
                val nextPayload = buildTvContextJson(token == null, visitorData).apply {
                    put("videoId", videoId)
                }
                val nextJson = postInnerTube(
                    url = "https://www.youtube.com/youtubei/v1/next?key=${SmartTubeAuthManager.API_KEY}",
                    payload = nextPayload,
                    accessToken = token
                )
                extractVideosFromJson(nextJson).filter {
                    val id = extractVideoId(it.url)
                    it.url.isNotBlank() && id != videoId && it.url != videoUrl
                }
            }.getOrDefault(emptyList())
        }

    private fun extractStreamsViaNewPipe(videoUrl: String): YouTubeExtractedStreams {
        val info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)
        val videoItem = YouTubeVideoItem(
            url = info.url,
            title = info.name,
            channelName = info.uploaderName ?: "YouTube",
            thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url,
            durationSeconds = info.duration,
            viewCount = info.viewCount,
            isLive = info.streamType == StreamType.LIVE_STREAM ||
                info.streamType == StreamType.AUDIO_LIVE_STREAM,
            channelId = extractChannelIdFromUrl(info.uploaderUrl)
        )

        val options = mutableListOf<YouTubeStreamOption>()

        val hlsUrl = info.hlsUrl
        val isLiveNow = videoItem.isLive
        if (isLiveNow && !hlsUrl.isNullOrBlank()) {
            options.add(
                YouTubeStreamOption(
                    label = "Live (Auto)",
                    height = 720,
                    videoUrl = hlsUrl,
                    audioUrl = null,
                    isHls = true
                )
            )
        }

        val audioTracks = extractAudioTracks(info.audioStreams)
        val bestAudioUrl = audioTracks.firstOrNull()?.audioUrl

        // Live broadcasts must play via HLS manifest rather than static DASH/MP4 urls that stall after 1 chunk
        if (bestAudioUrl != null && !(isLiveNow && !hlsUrl.isNullOrBlank())) {
            val groupedByHeight = info.videoOnlyStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .map { stream ->
                    val height = if (stream.height > 0) stream.height else parseHeight(stream.getResolution())
                    height to stream
                }
                .filter { it.first in 240..1080 }
                .groupBy { it.first }

            groupedByHeight.keys.sortedDescending().forEach { height ->
                val rawCandidates = groupedByHeight[height].orEmpty().map { it.second }
                val nonAv1 = rawCandidates.filterNot { isAv1Codec(it.codec) }
                val candidates = nonAv1.ifEmpty { rawCandidates }

                val bestVideo = candidates.sortedWith(
                    compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> {
                        codecPriority(it.codec, it.format)
                    }.thenBy {
                        // Prefer 30fps over 60fps for smoother car head unit decoding
                        if (it.fps > 30) 1 else 0
                    }.thenByDescending { it.fps }
                ).firstOrNull()

                if (bestVideo != null && !isAv1Codec(bestVideo.codec)) {
                    val fpsSuffix = if (bestVideo.fps > 30) "${bestVideo.fps}" else ""
                    options.add(
                        YouTubeStreamOption(
                            label = "${height}p$fpsSuffix",
                            height = height,
                            videoUrl = bestVideo.content,
                            audioUrl = bestAudioUrl,
                            isHls = false,
                            container = if (bestVideo.format == MediaFormat.WEBM ||
                                bestVideo.codec?.contains("vp", ignoreCase = true) == true
                            ) "webm" else "mp4"
                        )
                    )
                }
            }
        }

        // Always include progressive streams (e.g. 360p H.264) as safe fallback for VOD (never override live HLS)
        if (!(isLiveNow && !hlsUrl.isNullOrBlank())) {
            info.videoStreams
                .filter { it.isUrl && it.content.isNotBlank() && !isAv1Codec(it.codec) }
                .sortedWith(
                    compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> {
                        codecPriority(it.codec, it.format)
                    }.thenByDescending {
                        if (it.height > 0) it.height else parseHeight(it.getResolution())
                    }
                )
                .forEach { stream ->
                    val height = if (stream.height > 0) stream.height else parseHeight(stream.getResolution())
                    val label = if (height > 0) "${height}p (MP4)" else stream.getResolution()
                    if (options.none { it.height == height && it.audioUrl == null }) {
                        options.add(
                            YouTubeStreamOption(
                                label = label,
                                height = height,
                                videoUrl = stream.content,
                                audioUrl = null,
                                isHls = false
                            )
                        )
                    }
                }
        }

        if (!hlsUrl.isNullOrBlank() && options.none { it.isHls }) {
            options.add(
                YouTubeStreamOption(
                    label = "Auto (HLS)",
                    height = 720,
                    videoUrl = hlsUrl,
                    audioUrl = null,
                    isHls = true
                )
            )
        }

        if (options.isEmpty()) {
            error("ไม่พบสตรีมวิดีโอที่เล่นได้สำหรับคลิปนี้")
        }

        val relatedVideos = runCatching {
            info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .map { mapStreamInfoItem(it) }
                .filter { it.url != info.url && it.url.isNotBlank() }
        }.getOrDefault(emptyList())

        return YouTubeExtractedStreams(
            video = videoItem,
            options = options,
            audioTracks = audioTracks,
            selectedAudioIndex = 0,
            relatedVideos = relatedVideos
        )
    }

    private suspend fun extractStreamsViaInnerTube(
        videoId: String,
        originalUrl: String,
        preferredStartHeight: Int,
        isLiveHint: Boolean,
        excludeClients: Set<String>
    ): YouTubeExtractedStreams {
        val fastVisitorData = authManager.getCachedVisitorDataOnly()
        var resolvedToken: String? = null
        var tokenResolved = false
        val lazyToken: suspend () -> String? = {
            if (!tokenResolved) {
                tokenResolved = true
                resolvedToken = authManager.getValidAccessToken()
            }
            resolvedToken
        }
        var resolvedVisitorData: String? = fastVisitorData
        var visitorResolved = !fastVisitorData.isNullOrBlank()
        val lazyVisitorData: suspend () -> String? = {
            if (!visitorResolved) {
                visitorResolved = true
                resolvedVisitorData = authManager.getVisitorData()
            }
            resolvedVisitorData
        }
        var cachedSts: Int? = null
        var resolvedSts = false
        val lazySts: () -> Int? = {
            if (!resolvedSts) {
                resolvedSts = true
                cachedSts = runCatching {
                    YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId)
                }.getOrNull()
            }
            cachedSts
        }

        return resolveWorkingInnerTubeStreams(
            videoId = videoId,
            originalUrl = originalUrl,
            fastVisitorData = fastVisitorData,
            getAccessToken = lazyToken,
            getVisitorData = lazyVisitorData,
            preferredStartHeight = preferredStartHeight,
            isLiveHint = isLiveHint,
            excludeClients = excludeClients,
            getSignatureTimestamp = lazySts
        )
    }

    private fun parseInnerTubePlayerJson(
        videoId: String,
        originalUrl: String,
        token: String?,
        visitorData: String?,
        playerJson: JSONObject
    ): YouTubeExtractedStreams {
        val streamingData = playerJson.optJSONObject("streamingData")
            ?: error("ไม่พบสตรีมวิดีโอจาก YouTube InnerTube")

        val details = playerJson.optJSONObject("videoDetails")
        val title = details?.optString("title")?.takeIf { it.isNotBlank() } ?: "YouTube Video"
        val channelName = details?.optString("author")?.takeIf { it.isNotBlank() } ?: "YouTube"
        val channelId = details?.optString("channelId").orEmpty()
        val hlsUrl = streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() }
        val durationSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        val viewCount = details?.optString("viewCount")?.toLongOrNull() ?: 0L
        val isLive = details?.optBoolean("isLive", false) == true ||
            (details?.optBoolean("isLiveContent", false) == true && durationSec == 0L)
        val thumb = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val videoItem = YouTubeVideoItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            channelName = channelName,
            thumbnailUrl = thumb,
            durationSeconds = if (isLive) 0L else durationSec,
            viewCount = viewCount,
            isLive = isLive,
            durationText = if (isLive) "LIVE" else if (durationSec > 0L) formatDurationSeconds(durationSec) else "",
            channelId = channelId
        )

        val options = mutableListOf<YouTubeStreamOption>()
        var sortedAudioTracks: List<YouTubeAudioTrack> = emptyList()

        // Live broadcasts with HLS manifest should go straight to HLS without resolving adaptive/format URLs.
        if (!(isLive && !hlsUrl.isNullOrBlank())) {
            val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: JSONArray()
            val formats = streamingData.optJSONArray("formats") ?: JSONArray()

            data class RawAudioCandidate(
                val formatObj: JSONObject,
                val key: String,
                val label: String,
                val lang: String,
                val isOriginal: Boolean,
                val rank: Int,
                val bitrate: Int
            )
            val audioCandidatesByKey = linkedMapOf<String, MutableList<RawAudioCandidate>>()
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                if (!mime.startsWith("audio/") || !hasFormatUrlOrCipher(f)) continue
                val trackObj = f.optJSONObject("audioTrack")
                val lang = trackObj?.optString("id")?.substringBefore(".")?.lowercase(Locale.ROOT).orEmpty()
                val displayName = trackObj?.optString("displayName")?.takeIf { it.isNotBlank() } ?: ""
                val isDefault = trackObj?.optBoolean("audioIsDefault", false) == true
                val key = "$lang|$displayName"
                val mimeRank = when {
                    mime.contains("audio/mp4", ignoreCase = true) || mime.contains("mp4a", ignoreCase = true) -> 2
                    mime.contains("opus", ignoreCase = true) -> 1
                    else -> 0
                }
                val bitrate = f.optInt("bitrate", f.optInt("averageBitrate", 0))
                val label = when {
                    lang == "th" -> "ไทย (TH)"
                    displayName.isNotBlank() -> displayName
                    lang.isNotBlank() -> lang.uppercase(Locale.ROOT)
                    isDefault -> "เสียงหลัก (ต้นฉบับ)"
                    else -> "เสียงหลัก"
                }
                audioCandidatesByKey.getOrPut(key) { mutableListOf() }.add(
                    RawAudioCandidate(
                        formatObj = f,
                        key = key.ifBlank { "audio_$i" },
                        label = label,
                        lang = lang,
                        isOriginal = displayName.contains("original", true) || isDefault,
                        rank = mimeRank,
                        bitrate = bitrate
                    )
                )
            }
            val audioTracks = audioCandidatesByKey.values.mapNotNull { list ->
                val sorted = list.sortedWith(
                    compareByDescending<RawAudioCandidate> { it.rank }
                        .thenByDescending { it.bitrate }
                )
                sorted.firstNotNullOfOrNull { cand ->
                    val resolvedUrl = resolveFormatUrl(videoId, cand.formatObj) ?: return@firstNotNullOfOrNull null
                    val trackContainer = if (cand.formatObj.optString("mimeType").contains("webm", ignoreCase = true) ||
                        cand.formatObj.optString("mimeType").contains("opus", ignoreCase = true)
                    ) "webm" else "mp4"
                    YouTubeAudioTrack(
                        id = cand.key,
                        label = cand.label,
                        audioUrl = resolvedUrl,
                        languageCode = cand.lang,
                        isOriginal = cand.isOriginal,
                        container = trackContainer
                    )
                }
            }
            sortedAudioTracks = audioTracks.sortedWith(
                compareBy<YouTubeAudioTrack> {
                    when {
                        it.languageCode == "th" -> 0
                        it.isOriginal -> 1
                        else -> 2
                    }
                }
            )
            val bestAudioUrl = sortedAudioTracks.firstOrNull()?.audioUrl

            if (bestAudioUrl != null) {
                data class RawVideoCandidate(val formatObj: JSONObject, val codecRank: Int, val fps: Int)
                val videoCandidatesByHeight = linkedMapOf<Int, MutableList<RawVideoCandidate>>()
                for (i in 0 until adaptive.length()) {
                    val f = adaptive.optJSONObject(i) ?: continue
                    val mime = f.optString("mimeType")
                    if (!mime.startsWith("video/") || isAv1Codec(mime) || !hasFormatUrlOrCipher(f)) continue
                    val h = f.optInt("height", 0)
                    if (h !in 240..1080) continue
                    val fps = f.optInt("fps", 30)
                    val codecRank = when {
                        mime.contains("avc1", ignoreCase = true) || mime.contains("video/mp4", ignoreCase = true) -> 2
                        mime.contains("vp9", ignoreCase = true) -> 1
                        else -> 0
                    }
                    videoCandidatesByHeight.getOrPut(h) { mutableListOf() }
                        .add(RawVideoCandidate(f, codecRank, fps))
                }
                videoCandidatesByHeight.keys.sortedDescending().forEach { h ->
                    val sorted = videoCandidatesByHeight[h].orEmpty().sortedWith(
                        compareBy<RawVideoCandidate> { if (it.fps > 30) 1 else 0 }
                            .thenByDescending { it.codecRank }
                            .thenByDescending { it.fps }
                    )
                    val winner = sorted.firstNotNullOfOrNull { cand ->
                        val url = resolveFormatUrl(videoId, cand.formatObj) ?: return@firstNotNullOfOrNull null
                        val isWebm = cand.formatObj.optString("mimeType").contains("webm", ignoreCase = true) ||
                            cand.formatObj.optString("mimeType").contains("vp9", ignoreCase = true)
                        Triple(cand.fps, url, if (isWebm) "webm" else "mp4")
                    }
                    if (winner != null) {
                        val (fps, url, videoContainer) = winner
                        val suffix = if (fps > 30) "$fps" else ""
                        options.add(
                            YouTubeStreamOption(
                                label = "${h}p$suffix",
                                height = h,
                                videoUrl = url,
                                audioUrl = bestAudioUrl,
                                isHls = false,
                                container = videoContainer
                            )
                        )
                    }
                }
            }

            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                if (isAv1Codec(mime) || !hasFormatUrlOrCipher(f)) continue
                val h = f.optInt("height", 360)
                if (options.none { it.height == h && it.audioUrl == null }) {
                    val url = resolveFormatUrl(videoId, f) ?: continue
                    options.add(
                        YouTubeStreamOption(
                            label = "${h}p (MP4)",
                            height = h,
                            videoUrl = url,
                            audioUrl = null,
                            isHls = false
                        )
                    )
                }
            }
        }

        if (!hlsUrl.isNullOrBlank() && options.none { it.isHls }) {
            val hlsOpt = YouTubeStreamOption(
                label = if (isLive) "Live (Auto)" else "Auto (HLS)",
                height = 720,
                videoUrl = hlsUrl,
                audioUrl = null,
                isHls = true
            )
            if (isLive || options.isEmpty()) {
                options.add(0, hlsOpt)
            } else {
                options.add(hlsOpt)
            }
        }

        if (options.isEmpty()) {
            error("ไม่พบสตรีมวิดีโอที่เล่นได้สำหรับคลิปนี้")
        }

        val trackingObj = playerJson.optJSONObject("playbackTracking")
        val playbackUrl = trackingObj?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.takeIf { it.isNotBlank() }
        val watchtimeUrl = trackingObj?.optJSONObject("videostatsWatchtimeUrl")?.optString("baseUrl")?.takeIf { it.isNotBlank() }
        val tracking = if (playbackUrl != null || watchtimeUrl != null) {
            YouTubePlaybackTracking(
                videoId = videoId,
                playbackUrl = playbackUrl.orEmpty(),
                watchtimeUrl = watchtimeUrl.orEmpty(),
                cpn = generateCpn(),
                lengthSeconds = durationSec
            )
        } else {
            null
        }

        return YouTubeExtractedStreams(
            video = videoItem,
            options = options,
            audioTracks = sortedAudioTracks,
            selectedAudioIndex = 0,
            relatedVideos = emptyList(),
            tracking = tracking
        )
    }

    private fun hasFormatUrlOrCipher(formatObj: JSONObject): Boolean {
        return formatObj.optString("url").isNotBlank() ||
            formatObj.optString("signatureCipher").isNotBlank() ||
            formatObj.optString("cipher").isNotBlank()
    }

    private suspend fun resolveWorkingInnerTubeStreams(
        videoId: String,
        originalUrl: String,
        fastVisitorData: String?,
        getAccessToken: suspend () -> String?,
        getVisitorData: suspend () -> String?,
        preferredStartHeight: Int,
        isLiveHint: Boolean,
        excludeClients: Set<String>,
        getSignatureTimestamp: () -> Int?
    ): YouTubeExtractedStreams {
        var lastError = "ไม่สามารถดึงสตรีมจาก YouTube InnerTube"
        var nonEmbedError: String? = null
        var bestLowResFallback: YouTubeExtractedStreams? = null

        fun recordError(label: String, message: String?) {
            val clean = message?.trim()?.takeIf { it.isNotBlank() } ?: return
            if (clean.contains("LOGIN_REQUIRED", ignoreCase = true) ||
                clean.contains("confirm that you're not a bot", ignoreCase = true)
            ) {
                lastIpBotBlockAtMs = System.currentTimeMillis()
                if (label == "VISIONOS") {
                    visionOsVisitorData = null
                }
            }
            val formatted = "$label: $clean"
            lastError = formatted
            if (label != "WEB_EMBED") {
                nonEmbedError = formatted
            }
        }

        suspend fun tryCandidate(
            label: String,
            tokenForParse: String? = null,
            visitorForParse: String? = fastVisitorData,
            call: () -> JSONObject
        ): YouTubeExtractedStreams? {
            val res = runCatching(call)
            val json = res.getOrNull()
            if (json == null) {
                recordError(label, res.exceptionOrNull()?.message)
                return null
            }
            val playability = json.optJSONObject("playabilityStatus")
            val status = playability?.optString("status").orEmpty()
            val sd = json.optJSONObject("streamingData")
            if (status != "OK" || sd == null || !hasAnyStreamEntry(sd)) {
                recordError(label, playability?.optString("reason"))
                return null
            }
            val parsed = runCatching {
                parseInnerTubePlayerJson(
                    videoId = videoId,
                    originalUrl = originalUrl,
                    token = tokenForParse,
                    visitorData = visitorForParse,
                    playerJson = json
                )
            }.getOrElse { err ->
                recordError(label, err.message)
                return null
            }

            // If a Live-hinted item turns out to be an ended VOD, don't let ANDROID/IOS play 10s-403 adaptive DASH.
            if (isLiveHint && !parsed.video.isLive && (label == "ANDROID" || label == "IOS")) {
                recordError(label, "คลิปจบไลฟ์แล้ว ข้ามไปใช้ตัวเล่น VOD")
                return null
            }

            // ANDROID and IOS adaptive DASH without PoToken return HTTP 403 on chunk #1 (~10-32s);
            // keep only HLS or standalone progressive MP4 options for those clients on VOD.
            val sanitizedParsed = if (!parsed.video.isLive && (label == "ANDROID" || label == "IOS")) {
                val safeOpts = parsed.options.filter { it.isHls || it.audioUrl == null }
                if (safeOpts.isEmpty()) {
                    recordError(label, "สตรีม Adaptive DASH ของ $label ไม่มี Progressive/HLS สำรอง")
                    return null
                }
                parsed.copy(options = safeOpts)
            } else {
                parsed
            }

            val verified = filterPlayableOptions(
                extracted = sanitizedParsed,
                preferredStartHeight = preferredStartHeight,
                sourceClient = label
            )?.copy(sourceClient = label)
            if (verified == null) {
                recordError(label, "สตรีมตอบกลับ HTTP 403/เล่นไม่ได้")
                return null
            }
            // Live streams require an HLS manifest; otherwise single-segment DASH/MP4 URLs stall immediately
            if (verified.video.isLive && verified.options.none { it.isHls }) {
                recordError(label, "สตรีมสดไม่มี HLS manifest")
                return null
            }
            val hasHdOrHls = verified.options.any { it.isHls || it.height >= 480 }
            if (hasHdOrHls) {
                return verified
            }
            if (bestLowResFallback == null) {
                bestLowResFallback = verified
            }
            return null
        }

        suspend fun tryClientByLabel(label: String): YouTubeExtractedStreams? = when (label) {
            "VISIONOS" -> tryCandidate("VISIONOS", visitorForParse = visionOsVisitorData ?: fastVisitorData) {
                fetchVisionOsPlayerClient(videoId)
            }
            "ANDROID_VR" -> tryCandidate("ANDROID_VR") {
                fetchCustomPlayerClient(
                    videoId = videoId,
                    clientName = "ANDROID_VR",
                    clientVersion = "1.71.26",
                    headerClientId = "28",
                    userAgent = ANDROID_VR_USER_AGENT,
                    visitorData = fastVisitorData,
                    signatureTimestamp = null,
                    clientFields = {
                        put("deviceMake", "Oculus")
                        put("deviceModel", "Quest 3")
                        put("osName", "Android")
                        put("osVersion", "12L")
                        put("androidSdkVersion", 32)
                    }
                )
            }
            "ANDROID_KIDS" -> tryCandidate("ANDROID_KIDS") {
                fetchCustomPlayerClient(
                    videoId = videoId,
                    clientName = "ANDROID_KIDS",
                    clientVersion = "9.45.0",
                    headerClientId = "29",
                    userAgent = ANDROID_KIDS_USER_AGENT,
                    visitorData = fastVisitorData,
                    signatureTimestamp = null,
                    clientFields = {
                        put("osName", "Android")
                        put("osVersion", "14")
                        put("androidSdkVersion", 34)
                    }
                )
            }
            "ANDROID" -> tryCandidate("ANDROID") {
                fetchCustomPlayerClient(
                    videoId = videoId,
                    clientName = "ANDROID",
                    clientVersion = "20.10.38",
                    headerClientId = "3",
                    userAgent = ANDROID_USER_AGENT,
                    visitorData = fastVisitorData,
                    signatureTimestamp = null,
                    clientFields = {
                        put("osName", "Android")
                        put("osVersion", "14")
                        put("androidSdkVersion", 34)
                    }
                )
            }
            "IOS" -> tryCandidate("IOS") {
                fetchCustomPlayerClient(
                    videoId = videoId,
                    clientName = "IOS",
                    clientVersion = "20.10.4",
                    headerClientId = "5",
                    userAgent = IOS_USER_AGENT,
                    visitorData = fastVisitorData,
                    signatureTimestamp = null,
                    clientFields = {
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("osName", "iPhone")
                        put("osVersion", "18.3.1.22D72")
                    }
                )
            }
            "TV_AUTH" -> {
                val token = getAccessToken()
                val vd = getVisitorData()
                if (!token.isNullOrBlank()) {
                    tryCandidate("TV_AUTH", tokenForParse = token, visitorForParse = vd) {
                        val payload = buildTvContextJson(isGuest = false, visitorData = vd).apply {
                            put("videoId", videoId)
                            attachPlaybackContext(getSignatureTimestamp())
                        }
                        postInnerTube(
                            url = "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}",
                            payload = payload,
                            accessToken = token
                        )
                    }
                } else {
                    null
                }
            }
            "TV_GUEST" -> {
                val vd = getVisitorData()
                tryCandidate("TV_GUEST", visitorForParse = vd) {
                    val payload = buildTvContextJson(isGuest = true, visitorData = vd).apply {
                        put("videoId", videoId)
                        attachPlaybackContext(getSignatureTimestamp())
                    }
                    postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = null
                    )
                }
            }
            "MWEB" -> {
                val vd = getVisitorData()
                tryCandidate("MWEB", visitorForParse = vd) {
                    fetchCustomPlayerClient(
                        videoId = videoId,
                        clientName = "MWEB",
                        clientVersion = "2.20260301.01.00",
                        headerClientId = "2",
                        userAgent = MWEB_USER_AGENT,
                        visitorData = vd,
                        signatureTimestamp = getSignatureTimestamp()
                    )
                }
            }
            "WEB_SAFARI" -> {
                val vd = getVisitorData()
                tryCandidate("WEB_SAFARI", visitorForParse = vd) {
                    fetchCustomPlayerClient(
                        videoId = videoId,
                        clientName = "WEB",
                        clientVersion = "2.20260301.01.00",
                        headerClientId = "1",
                        userAgent = SAFARI_USER_AGENT,
                        visitorData = vd,
                        signatureTimestamp = getSignatureTimestamp()
                    )
                }
            }
            "TV_EMBED" -> {
                val vd = getVisitorData()
                tryCandidate("TV_EMBED", visitorForParse = vd) {
                    fetchCustomPlayerClient(
                        videoId = videoId,
                        clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                        clientVersion = "2.0",
                        headerClientId = "85",
                        userAgent = SmartTubeAuthManager.TV_USER_AGENT,
                        visitorData = vd,
                        signatureTimestamp = getSignatureTimestamp(),
                        extraClientContext = {
                            put(
                                "thirdParty",
                                JSONObject().put("embedUrl", "https://www.youtube.com/")
                            )
                        }
                    )
                }
            }
            "WEB_EMBED" -> {
                val vd = getVisitorData()
                tryCandidate("WEB_EMBED", visitorForParse = vd) {
                    fetchCustomPlayerClient(
                        videoId = videoId,
                        clientName = "WEB_EMBEDDED_PLAYER",
                        clientVersion = "1.20260301.01.00",
                        headerClientId = "56",
                        userAgent = DownloaderImpl.USER_AGENT,
                        visitorData = vd,
                        signatureTimestamp = getSignatureTimestamp(),
                        extraClientContext = {
                            put(
                                "thirdParty",
                                JSONObject().put("embedUrl", "https://www.youtube.com/")
                            )
                        }
                    )
                }
            }
            else -> null
        }

        val isLoggedIn = authManager.accountState.value.isLoggedIn
        val recentBotBlock = (System.currentTimeMillis() - lastIpBotBlockAtMs) < 15 * 60_000L
        val orderedClients = when {
            isLiveHint && isLoggedIn && recentBotBlock ->
                listOf("TV_AUTH", "ANDROID_VR", "ANDROID", "VISIONOS", "IOS", "TV_EMBED", "TV_GUEST", "WEB_SAFARI", "MWEB", "WEB_EMBED")
            isLiveHint ->
                listOf("ANDROID", "ANDROID_VR", "VISIONOS", "IOS", "TV_AUTH", "TV_EMBED", "TV_GUEST", "WEB_SAFARI", "MWEB", "WEB_EMBED")
            isLoggedIn && recentBotBlock ->
                listOf("TV_AUTH", "ANDROID_VR", "TV_EMBED", "VISIONOS", "IOS", "ANDROID", "ANDROID_KIDS", "TV_GUEST", "MWEB", "WEB_SAFARI", "WEB_EMBED")
            isLoggedIn ->
                listOf("VISIONOS", "ANDROID_VR", "TV_AUTH", "IOS", "ANDROID", "ANDROID_KIDS", "TV_EMBED", "TV_GUEST", "MWEB", "WEB_SAFARI", "WEB_EMBED")
            else ->
                listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID", "ANDROID_KIDS", "TV_EMBED", "TV_GUEST", "MWEB", "WEB_SAFARI", "WEB_EMBED")
        }

        val primaryOrder = orderedClients.filter { it !in excludeClients }
        val deferredExcluded = orderedClients.filter { it in excludeClients }

        for (label in primaryOrder) {
            tryClientByLabel(label)?.let { return it }
        }
        for (label in deferredExcluded) {
            tryClientByLabel(label)?.let { return it }
        }

        return bestLowResFallback ?: error(nonEmbedError ?: lastError)
    }

    private suspend fun filterPlayableOptions(
        extracted: YouTubeExtractedStreams,
        preferredStartHeight: Int = 720,
        sourceClient: String = ""
    ): YouTubeExtractedStreams? {
        val opts = extracted.options
        if (opts.isEmpty()) return null

        val primaryOpt = opts.firstOrNull { it.height in 1..preferredStartHeight } ?: opts.last()

        // For Live HLS streams, expand the master playlist into fixed-resolution variant options
        // (when muxed without separate TYPE=AUDIO groups) so ExoPlayer avoids mid-stream ABR switches.
        if (extracted.video.isLive && primaryOpt.isHls) {
            val expanded = expandAndProbeLiveHlsOptions(
                masterUrl = primaryOpt.videoUrl,
                preferredStartHeight = preferredStartHeight,
                sourceClient = sourceClient
            )
            if (expanded != null) {
                return extracted.copy(options = expanded)
            }
            return null
        }

        // Non-live VISIONOS plain streams are already playable; skipping redundant probeClient handshakes cuts startup latency.
        if (!extracted.video.isLive && sourceClient == "VISIONOS" && !primaryOpt.isHls) {
            return extracted
        }

        suspend fun probeSingleOption(opt: YouTubeStreamOption): Boolean = coroutineScope {
            val videoJob = async(Dispatchers.IO) { probeStreamPlayable(opt.videoUrl, opt.isHls, sourceClient) }
            val aud = opt.audioUrl
            val audioJob = if (!opt.isHls && !aud.isNullOrBlank()) {
                async(Dispatchers.IO) { probeStreamPlayable(aud, isHls = false, sourceClient = sourceClient) }
            } else {
                null
            }
            val vOk = videoJob.await()
            val aOk = audioJob?.await() ?: true
            vOk && aOk
        }

        // Fast-path: verify the primary starting option first; if it passes on this client, start playback immediately.
        if (probeSingleOption(primaryOpt)) {
            return extracted
        }

        val remainingOpts = opts.filter { it !== primaryOpt }
        if (remainingOpts.isEmpty()) return null

        val fallbackCandidates = if (sourceClient == "TV_AUTH" || sourceClient == "TV_EMBED") {
            listOfNotNull(
                remainingOpts.firstOrNull { !it.isHls && it.audioUrl == null },
                remainingOpts.firstOrNull { it.isHls },
                remainingOpts.lastOrNull()
            ).distinctBy { it.videoUrl }
        } else {
            listOfNotNull(
                remainingOpts.firstOrNull { !it.isHls && it.audioUrl == null }
                    ?: remainingOpts.firstOrNull { it.isHls }
                    ?: remainingOpts.lastOrNull()
            )
        }

        for (candidate in fallbackCandidates) {
            if (probeSingleOption(candidate)) {
                return extracted.copy(options = listOf(candidate))
            }
        }
        return null
    }

    private fun expandAndProbeLiveHlsOptions(
        masterUrl: String,
        preferredStartHeight: Int,
        sourceClient: String
    ): List<YouTubeStreamOption>? {
        val ua = userAgentForClient(sourceClient, masterUrl)
        return runCatching {
            val masterText = probeClient.newCall(
                Request.Builder().url(masterUrl).header("User-Agent", ua).build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string().orEmpty()
            }
            if (masterText.isBlank()) return@runCatching null

            val hasSeparateAudio = masterText.contains("TYPE=AUDIO", ignoreCase = true)
            val variants = mutableListOf<YouTubeStreamOption>()
            if (!hasSeparateAudio) {
                var pendingHeight: Int? = null
                var pendingFps = 30
                masterText.lineSequence().forEach { rawLine ->
                    val line = rawLine.trim()
                    if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                        val resMatch = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE).find(line)
                        pendingHeight = resMatch?.groupValues?.get(1)?.toIntOrNull()
                        val fpsMatch = Regex("""FRAME-RATE=(\d+)""", RegexOption.IGNORE_CASE).find(line)
                        pendingFps = fpsMatch?.groupValues?.get(1)?.toIntOrNull() ?: 30
                    } else if (line.startsWith("https://") || line.startsWith("http://")) {
                        val h = pendingHeight
                        pendingHeight = null
                        if (h != null && h in 360..1080) {
                            val fpsTag = if (pendingFps > 30) "${pendingFps}" else ""
                            variants.add(
                                YouTubeStreamOption(
                                    label = "Live ${h}p$fpsTag",
                                    height = h,
                                    videoUrl = line,
                                    audioUrl = null,
                                    isHls = true
                                )
                            )
                        }
                    } else if (!line.startsWith("#") && line.isNotBlank()) {
                        pendingHeight = null
                    }
                }
            }

            val dedupedVariants = variants
                .sortedWith(
                    compareByDescending<YouTubeStreamOption> { it.height }
                        .thenBy { if (it.label.contains("60") || it.label.contains("50")) 1 else 0 }
                )
                .distinctBy { it.height }

            // Probe the primary variant (or master playlist if separate audio) before returning
            val probeTargetUrl = dedupedVariants
                .firstOrNull { it.height in 1..preferredStartHeight }?.videoUrl
                ?: dedupedVariants.lastOrNull()?.videoUrl
                ?: masterUrl

            val variantOrFirstUrl = if (probeTargetUrl == masterUrl) {
                masterText.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                    ?: return@runCatching null
            } else {
                probeTargetUrl
            }

            val segmentUrl = if (variantOrFirstUrl.contains(".m3u8", ignoreCase = true)) {
                val variantText = probeClient.newCall(
                    Request.Builder().url(variantOrFirstUrl).header("User-Agent", ua).build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string().orEmpty()
                }
                variantText.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                    ?: return@runCatching null
            } else {
                variantOrFirstUrl
            }

            val segOk = probeClient.newCall(
                Request.Builder()
                    .url(segmentUrl)
                    .header("User-Agent", ua)
                    .header("Range", "bytes=0-1023")
                    .build()
            ).execute().use { resp ->
                resp.code == 200 || resp.code == 206
            }
            if (!segOk) return@runCatching null

            val masterOpt = YouTubeStreamOption(
                label = "Live (Auto)",
                height = 720,
                videoUrl = masterUrl,
                audioUrl = null,
                isHls = true
            )
            if (dedupedVariants.isEmpty()) {
                listOf(masterOpt)
            } else {
                dedupedVariants + masterOpt
            }
        }.getOrNull()
    }

    private fun probeStreamPlayable(
        url: String,
        isHls: Boolean,
        sourceClient: String = ""
    ): Boolean {
        if (url.isBlank()) return false
        val ua = userAgentForClient(sourceClient, url)
        if (isHls) {
            return probeHlsPlayable(url, ua)
        }
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Range", "bytes=0-1023")
                .build()
            probeClient.newCall(req).execute().use { resp ->
                resp.code == 206 || resp.code == 200
            }
        }.getOrDefault(false)
    }

    private fun probeHlsPlayable(masterUrl: String, ua: String): Boolean {
        return runCatching {
            val masterText = probeClient.newCall(
                Request.Builder().url(masterUrl).header("User-Agent", ua).build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                resp.body?.string().orEmpty()
            }
            val firstUrl = masterText.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                ?: return@runCatching false

            val segmentUrl = if (firstUrl.contains(".m3u8", ignoreCase = true)) {
                val variantText = probeClient.newCall(
                    Request.Builder().url(firstUrl).header("User-Agent", ua).build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching false
                    resp.body?.string().orEmpty()
                }
                variantText.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                    ?: return@runCatching false
            } else {
                firstUrl
            }

            probeClient.newCall(
                Request.Builder()
                    .url(segmentUrl)
                    .header("User-Agent", ua)
                    .header("Range", "bytes=0-1023")
                    .build()
            ).execute().use { resp ->
                resp.code == 200 || resp.code == 206
            }
        }.getOrDefault(false)
    }

    private fun JSONObject.attachPlaybackContext(signatureTimestamp: Int?) {
        if (signatureTimestamp == null) return
        put(
            "playbackContext",
            JSONObject().put(
                "contentPlaybackContext",
                JSONObject()
                    .put("html5Preference", "HTML5_PREF_WANTS")
                    .put("signatureTimestamp", signatureTimestamp)
            )
        )
    }

    private fun buildVisionOsClientJson(visitorData: String?): JSONObject {
        return JSONObject().apply {
            put("clientName", "VISIONOS")
            put("clientVersion", "1.04")
            put("clientScreen", "WATCH")
            put("platform", "MOBILE")
            put("deviceMake", "Apple")
            put("deviceModel", "RealityDevice17,1")
            put("osName", "visionOS")
            put("osVersion", "26.6.0.23O770")
            put("hl", "th")
            put("gl", "TH")
            put("utcOffsetMinutes", 420)
            if (!visitorData.isNullOrBlank()) {
                put("visitorData", visitorData)
            }
        }
    }

    private fun getOrFetchVisionOsVisitorData(forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            visionOsVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
        }
        synchronized(visionOsVisitorLock) {
            if (!forceRefresh) {
                visionOsVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
            }
            val payload = JSONObject().apply {
                put("context", JSONObject().put("client", buildVisionOsClientJson(visitorData = null)))
            }
            val bodyBytes = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
            val endpoints = listOf(
                "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false",
                "https://youtubei.googleapis.com/youtubei/v1/visitor_id?prettyPrint=false"
            )
            var fetched: String? = null
            for (ep in endpoints) {
                val req = Request.Builder()
                    .url(ep)
                    .header("User-Agent", VISIONOS_USER_AGENT)
                    .header("X-YouTube-Client-Name", "101")
                    .header("X-YouTube-Client-Version", "1.04")
                    .header("X-Goog-Api-Format-Version", "2")
                    .post(bodyBytes)
                    .build()
                fetched = runCatching {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        val json = JSONObject(body)
                        json.optJSONObject("responseContext")
                            ?.optString("visitorData")
                            ?.takeIf { it.isNotBlank() }
                            ?: Regex(""""visitorData"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
                    }
                }.getOrNull()
                if (!fetched.isNullOrBlank()) break
            }
            if (!fetched.isNullOrBlank()) {
                visionOsVisitorData = fetched
            } else if (forceRefresh) {
                visionOsVisitorData = null
            }
            return visionOsVisitorData
        }
    }

    private fun fetchVisionOsPlayerClient(videoId: String): JSONObject {
        fun postWithVisitor(endpointUrl: String, vd: String?): JSONObject {
            val payload = JSONObject().apply {
                put("context", JSONObject().put("client", buildVisionOsClientJson(vd)))
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val req = Request.Builder()
                .url(endpointUrl)
                .header("User-Agent", VISIONOS_USER_AGENT)
                .header("X-YouTube-Client-Name", "101")
                .header("X-YouTube-Client-Version", "1.04")
                .header("X-Goog-Api-Format-Version", "2")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                return JSONObject(resp.body?.string().orEmpty())
            }
        }

        val initialVd = getOrFetchVisionOsVisitorData(forceRefresh = false)
        val firstAttempt = runCatching {
            postWithVisitor(
                "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}&prettyPrint=false",
                initialVd
            )
        }.getOrNull()
        val firstStatus = firstAttempt?.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
        if (firstAttempt != null && firstStatus == "OK") {
            return firstAttempt
        }

        val refreshedVd = getOrFetchVisionOsVisitorData(forceRefresh = true) ?: initialVd
        val gapiAttempt = runCatching {
            postWithVisitor(
                "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false&t=${generateTParam()}&id=$videoId",
                refreshedVd
            )
        }.getOrNull()
        if (gapiAttempt != null) {
            return gapiAttempt
        }
        return firstAttempt ?: postWithVisitor(
            "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}&prettyPrint=false",
            refreshedVd
        )
    }

    private fun generateTParam(): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
        return buildString(12) {
            repeat(12) {
                append(chars[random.nextInt(chars.length)])
            }
        }
    }

    private fun fetchCustomPlayerClient(
        videoId: String,
        clientName: String,
        clientVersion: String,
        headerClientId: String,
        userAgent: String,
        visitorData: String?,
        signatureTimestamp: Int?,
        clientFields: JSONObject.() -> Unit = {},
        extraClientContext: JSONObject.() -> Unit = {}
    ): JSONObject {
        val clientObj = JSONObject().apply {
            put("clientName", clientName)
            put("clientVersion", clientVersion)
            put("hl", "th")
            put("gl", "TH")
            put("utcOffsetMinutes", 420)
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
            clientFields()
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
            extraClientContext()
        }
        val payload = JSONObject().apply {
            put("context", contextObj)
            put("videoId", videoId)
            put("racyCheckOk", true)
            put("contentCheckOk", true)
            attachPlaybackContext(signatureTimestamp)
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}")
            .header("User-Agent", userAgent)
            .header("X-YouTube-Client-Name", headerClientId)
            .header("X-YouTube-Client-Version", clientVersion)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return JSONObject(resp.body?.string().orEmpty())
        }
    }

    private fun hasAnyStreamEntry(sd: JSONObject): Boolean {
        if (sd.optString("hlsManifestUrl").isNotBlank()) return true
        fun hasEntries(arr: JSONArray?): Boolean {
            if (arr == null) return false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("url").isNotBlank() ||
                    obj.optString("signatureCipher").isNotBlank() ||
                    obj.optString("cipher").isNotBlank()
                ) {
                    return true
                }
            }
            return false
        }
        return hasEntries(sd.optJSONArray("formats")) || hasEntries(sd.optJSONArray("adaptiveFormats"))
    }

    private fun resolveFormatUrl(videoId: String, formatObj: JSONObject): String? {
        val directUrl = formatObj.optString("url")
        if (directUrl.isNotBlank()) {
            return deobfuscateThrottleUrl(videoId, directUrl)
        }
        val rawCipher = formatObj.optString("signatureCipher").ifBlank { formatObj.optString("cipher") }
        if (rawCipher.isBlank()) return null

        val params = mutableMapOf<String, String>()
        rawCipher.split("&").forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                params[k] = v
            }
        }
        val baseUrl = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val encryptedSig = params["s"]
        val sigParam = params["sp"]?.takeIf { it.isNotBlank() } ?: "sig"
        val signedUrl = if (!encryptedSig.isNullOrBlank()) {
            val decryptedSig = runCatching {
                YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, encryptedSig)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val sep = if (baseUrl.contains("?")) "&" else "?"
            "$baseUrl$sep$sigParam=${URLEncoder.encode(decryptedSig, "UTF-8")}"
        } else {
            baseUrl
        }
        return deobfuscateThrottleUrl(videoId, signedUrl)
    }

    private fun deobfuscateThrottleUrl(videoId: String, rawUrl: String): String {
        if (!rawUrl.contains("&n=") && !rawUrl.contains("?n=")) {
            return rawUrl
        }
        return runCatching {
            YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, rawUrl)
        }.getOrDefault(rawUrl)
    }

    fun extractVideoId(url: String): String? {
        Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
        Regex("""(?:youtu\.be|shorts|live|embed)/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
        return null
    }

    private fun extractChannelIdFromUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return Regex("""(UC[A-Za-z0-9_-]{20,})""").find(url)?.groupValues?.get(1).orEmpty()
    }

    private fun extractAudioTracks(audioStreams: List<AudioStream>): List<YouTubeAudioTrack> {
        val validStreams = audioStreams.filter { it.isUrl && it.content.isNotBlank() }
        if (validStreams.isEmpty()) return emptyList()

        val grouped = validStreams.groupBy { stream ->
            val lang = stream.audioLocale?.language?.lowercase(Locale.ROOT).orEmpty()
            val trackTypeName = stream.audioTrackType?.name ?: "DEFAULT"
            val trackName = stream.audioTrackName?.trim().orEmpty()
            "$lang|$trackTypeName|$trackName"
        }

        val representatives = grouped.values.mapNotNull { candidates ->
            candidates.sortedWith(
                compareByDescending<AudioStream> { it.format == MediaFormat.M4A }
                    .thenByDescending { it.averageBitrate }
            ).firstOrNull()
        }

        val ranked = representatives.sortedWith(
            compareBy<AudioStream> { audioTrackPriority(it) }
                .thenByDescending { it.format == MediaFormat.M4A }
                .thenByDescending { it.averageBitrate }
        )

        val singleTrack = ranked.size <= 1
        val usedLabels = mutableMapOf<String, Int>()
        return ranked.mapIndexed { idx, stream ->
            val lang = stream.audioLocale?.language?.lowercase(Locale.ROOT).orEmpty()
            val baseLabel = formatAudioTrackLabel(stream, singleTrack = singleTrack)
            val count = (usedLabels[baseLabel] ?: 0) + 1
            usedLabels[baseLabel] = count
            val finalLabel = if (count > 1) "$baseLabel ($count)" else baseLabel
            val audioContainer = if (stream.format == MediaFormat.WEBM ||
                stream.codec?.contains("opus", ignoreCase = true) == true
            ) "webm" else "mp4"
            YouTubeAudioTrack(
                id = stream.audioTrackId?.takeIf { it.isNotBlank() } ?: "${lang}_$idx",
                label = finalLabel,
                audioUrl = stream.content,
                languageCode = lang,
                isOriginal = stream.audioTrackType == AudioTrackType.ORIGINAL || stream.audioTrackType == null,
                container = audioContainer
            )
        }
    }

    private fun audioTrackPriority(stream: AudioStream): Int {
        val lang = stream.audioLocale?.language?.lowercase(Locale.ROOT).orEmpty()
        val trackType = stream.audioTrackType
        val isThai = lang == "th" ||
            stream.audioTrackName?.contains("thai", ignoreCase = true) == true ||
            stream.audioTrackName?.contains("ไทย") == true
        return when {
            isThai && (trackType == AudioTrackType.ORIGINAL || trackType == null) -> 0
            isThai -> 1
            trackType == AudioTrackType.ORIGINAL -> 2
            trackType == null -> 3
            trackType == AudioTrackType.SECONDARY -> 4
            trackType == AudioTrackType.DUBBED -> 5
            trackType == AudioTrackType.DESCRIPTIVE -> 6
            else -> 7
        }
    }

    private fun formatAudioTrackLabel(stream: AudioStream, singleTrack: Boolean): String {
        val locale = stream.audioLocale
        val langCode = locale?.language?.lowercase(Locale.ROOT).orEmpty()
        val langDisplay = when (langCode) {
            "th" -> "ไทย"
            "en" -> "อังกฤษ"
            "ja" -> "ญี่ปุ่น"
            "ko" -> "เกาหลี"
            "zh" -> "จีน"
            "vi" -> "เวียดนาม"
            "id" -> "อินโดนีเซีย"
            "ms" -> "มาเลย์"
            "hi" -> "ฮินดี"
            "es" -> "สเปน"
            "fr" -> "ฝรั่งเศส"
            "de" -> "เยอรมัน"
            "" -> stream.audioTrackName?.trim()?.takeIf { it.isNotBlank() }
                ?: if (singleTrack) "เสียงหลัก" else "เสียงอื่นๆ"
            else -> locale?.getDisplayLanguage(Locale("th"))
                ?.replaceFirstChar { it.uppercase() }
                ?.takeIf { it.isNotBlank() }
                ?: langCode.uppercase(Locale.ROOT)
        }

        val typeTag = when (stream.audioTrackType) {
            AudioTrackType.ORIGINAL -> "ต้นฉบับ"
            AudioTrackType.DUBBED -> "พากย์เสียง"
            AudioTrackType.DESCRIPTIVE -> "บรรยายภาพ"
            AudioTrackType.SECONDARY -> "เสียงรอง"
            null -> if (singleTrack) "ต้นฉบับ" else null
        }

        return if (typeTag != null && !langDisplay.contains(typeTag)) {
            "$langDisplay ($typeTag)"
        } else {
            langDisplay
        }
    }

    private fun fetchBrowse(
        browseId: String,
        params: String?,
        accessToken: String?,
        visitorData: String?
    ): List<YouTubeVideoItem> = fetchBrowsePaged(browseId, params, accessToken, visitorData).items

    private fun fetchBrowsePaged(
        browseId: String,
        params: String?,
        accessToken: String?,
        visitorData: String?
    ): YouTubePagedResult {
        val payload = buildTvContextJson(accessToken == null, visitorData).apply {
            put("browseId", browseId)
            if (!params.isNullOrBlank()) {
                put("params", params)
            }
        }
        val json = postInnerTube(
            url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
            payload = payload,
            accessToken = accessToken
        )
        return extractPagedFromJson(json, continuationIsSearch = false)
    }

    private fun buildTvContextJson(isGuest: Boolean, visitorData: String?): JSONObject {
        val clientObj = JSONObject().apply {
            put("clientName", SmartTubeAuthManager.TV_CLIENT_NAME)
            put("clientVersion", SmartTubeAuthManager.TV_CLIENT_VERSION)
            put("clientScreen", "WATCH")
            put("hl", "th")
            put("gl", "TH")
            put("utcOffsetMinutes", 420)
            if (isGuest && !visitorData.isNullOrBlank()) {
                put("visitorData", visitorData)
            }
            put(
                "tvAppInfo",
                JSONObject().apply {
                    put("appQuality", "TV_APP_QUALITY_FULL_ANIMATION")
                    put("zylonLeftNav", true)
                }
            )
            put("webpSupport", false)
            put("animatedWebpSupport", true)
        }
        return JSONObject().apply {
            put(
                "context",
                JSONObject().apply {
                    put("client", clientObj)
                    put(
                        "user",
                        JSONObject().apply {
                            put("enableSafetyMode", false)
                            put("lockedSafetyMode", false)
                        }
                    )
                }
            )
            put("racyCheckOk", true)
            put("contentCheckOk", true)
        }
    }

    private fun postInnerTube(
        url: String,
        payload: JSONObject,
        accessToken: String?
    ): JSONObject {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", SmartTubeAuthManager.TV_USER_AGENT)
            .header("Referer", "https://www.youtube.com/tv")
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", SmartTubeAuthManager.TV_CLIENT_VERSION)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

        if (!accessToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $accessToken")
        }

        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("โหลดข้อมูล YouTube ไม่สำเร็จ (HTTP ${resp.code})")
            }
            return JSONObject(body)
        }
    }

    private fun extractPagedFromJson(root: JSONObject, continuationIsSearch: Boolean): YouTubePagedResult {
        return YouTubePagedResult(
            items = extractVideosFromJson(root),
            continuationToken = extractContinuationToken(root),
            continuationIsSearch = continuationIsSearch
        )
    }

    private fun extractContinuationToken(root: JSONObject): String? {
        var token: String? = null
        fun walk(node: Any?) {
            if (token != null) return
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("continuationItemRenderer")?.let { cir ->
                        val t = cir.optJSONObject("continuationEndpoint")
                            ?.optJSONObject("continuationCommand")
                            ?.optString("token")
                            ?.takeIf { it.isNotBlank() }
                        if (t != null) {
                            token = t
                            return
                        }
                    }
                    node.optJSONObject("nextContinuationData")?.let { ncd ->
                        val t = ncd.optString("continuation").takeIf { it.isNotBlank() }
                        if (t != null) {
                            token = t
                            return
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && token == null) {
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (token != null) break
                        walk(node.opt(i))
                    }
                }
            }
        }
        walk(root)
        return token
    }

    private fun extractVideosFromJson(root: JSONObject): List<YouTubeVideoItem> {
        val regularResults = mutableListOf<YouTubeVideoItem>()
        val shortResults = mutableListOf<YouTubeVideoItem>()
        val seenIds = mutableSetOf<String>()

        fun addItem(item: YouTubeVideoItem, isShort: Boolean = false) {
            if (!seenIds.add(item.url)) return
            if (isShort) {
                shortResults.add(item)
            } else {
                regularResults.add(item)
            }
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("tileRenderer")?.let { tile ->
                        parseTileRenderer(tile)?.let { addItem(it) }
                    }
                    node.optJSONObject("videoRenderer")?.let { vr ->
                        parseVideoRenderer(vr)?.let { addItem(it) }
                    }
                    node.optJSONObject("gridVideoRenderer")?.let { gvr ->
                        parseVideoRenderer(gvr)?.let { addItem(it) }
                    }
                    node.optJSONObject("compactVideoRenderer")?.let { cvr ->
                        parseVideoRenderer(cvr)?.let { addItem(it) }
                    }
                    node.optJSONObject("lockupViewModel")?.let { lockup ->
                        parseLockupViewModel(lockup)?.let { (item, isShort) ->
                            addItem(item, isShort = isShort)
                        }
                    }

                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key != "tileRenderer" &&
                            key != "videoRenderer" &&
                            key != "gridVideoRenderer" &&
                            key != "compactVideoRenderer" &&
                            key != "lockupViewModel"
                        ) {
                            walk(node.opt(key))
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i))
                    }
                }
            }
        }

        walk(root)
        return regularResults + shortResults
    }

    private fun extractChannelsFromJson(root: JSONObject): List<YouTubeChannelItem> {
        val result = linkedMapOf<String, YouTubeChannelItem>()

        fun normalizeThumb(url: String?): String? {
            val trimmed = url?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        }

        fun addChannel(ch: YouTubeChannelItem?) {
            if (ch != null && ch.channelId.startsWith("UC") && ch.title.isNotBlank()) {
                val fixed = ch.copy(thumbnailUrl = normalizeThumb(ch.thumbnailUrl))
                val prev = result[fixed.channelId]
                if (prev == null) {
                    result[fixed.channelId] = fixed
                } else {
                    result[fixed.channelId] = prev.copy(
                        thumbnailUrl = prev.thumbnailUrl ?: fixed.thumbnailUrl,
                        subscriberText = prev.subscriberText.ifBlank { fixed.subscriberText }
                    )
                }
            }
        }

        fun pickThumb(obj: JSONObject?): String? {
            return obj?.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }?.let { normalizeThumb(it) }
        }

        fun pickImageSources(obj: JSONObject?): String? {
            return obj?.optJSONArray("sources")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }?.let { normalizeThumb(it) }
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("guideEntryRenderer")?.let { entry ->
                        val cid = entry.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId").orEmpty()
                        val title = readText(entry.optJSONObject("formattedTitle"))
                            .ifBlank { entry.optJSONObject("accessibility")?.optJSONObject("accessibilityData")?.optString("label").orEmpty() }
                        val thumb = pickThumb(entry.optJSONObject("thumbnail"))
                        addChannel(YouTubeChannelItem(channelId = cid, title = title, thumbnailUrl = thumb))
                    }

                    listOf("channelRenderer", "gridChannelRenderer", "compactChannelRenderer").forEach { key ->
                        node.optJSONObject(key)?.let { cr ->
                            val cid = cr.optString("channelId").ifBlank {
                                cr.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                            }
                            val title = readText(cr.optJSONObject("title"))
                            val thumb = pickThumb(cr.optJSONObject("thumbnail"))
                            val subs = readText(cr.optJSONObject("subscriberCountText"))
                                .ifBlank { readText(cr.optJSONObject("videoCountText")) }
                            addChannel(YouTubeChannelItem(channelId = cid, title = title, thumbnailUrl = thumb, subscriberText = subs))
                        }
                    }

                    node.optJSONObject("tileRenderer")?.let { tile ->
                        val browseId = tile.optJSONObject("onSelectCommand")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId").orEmpty()
                        if (browseId.startsWith("UC") || tile.optString("contentType") == "TILE_CONTENT_TYPE_CHANNEL") {
                            val cid = browseId.ifBlank { tile.optString("contentId") }
                            val meta = tile.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
                            val header = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
                            val title = readText(meta?.optJSONObject("title"))
                                .ifBlank { readText(header?.optJSONObject("title")) }
                            val thumb = pickThumb(header?.optJSONObject("thumbnail"))
                            addChannel(YouTubeChannelItem(channelId = cid, title = title, thumbnailUrl = thumb))
                        }
                    }

                    node.optJSONObject("lockupViewModel")?.let { lockup ->
                        val browseId = lockup.optJSONObject("rendererContext")
                            ?.optJSONObject("commandContext")
                            ?.optJSONObject("onTap")
                            ?.optJSONObject("innertubeCommand")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId").orEmpty()
                        if (browseId.startsWith("UC") || lockup.optString("contentType") == "LOCKUP_CONTENT_TYPE_CHANNEL") {
                            val cid = browseId.ifBlank { lockup.optString("contentId") }
                            val meta = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                            val title = meta?.optJSONObject("title")?.optString("content")?.takeIf { it.isNotBlank() }
                                ?: readText(meta?.optJSONObject("title"))
                            val ci = lockup.optJSONObject("contentImage")
                            val thumb = pickImageSources(ci?.optJSONObject("avatarViewModel")?.optJSONObject("image"))
                                ?: pickImageSources(
                                    ci?.optJSONObject("decoratedAvatarViewModel")
                                        ?.optJSONObject("avatar")
                                        ?.optJSONObject("avatarViewModel")
                                        ?.optJSONObject("image")
                                )
                                ?: pickImageSources(ci?.optJSONObject("thumbnailViewModel")?.optJSONObject("image"))
                            addChannel(YouTubeChannelItem(channelId = cid, title = title, thumbnailUrl = thumb))
                        }
                    }

                    // Extract channel + avatar directly from videoRenderer / gridVideoRenderer owner & channelThumbnail
                    val ownerObj = node.optJSONObject("shortBylineText") ?: node.optJSONObject("ownerText")
                    if (ownerObj != null) {
                        val runs = ownerObj.optJSONArray("runs")
                        if (runs != null && runs.length() > 0) {
                            val first = runs.optJSONObject(0)
                            val title = first?.optString("text").orEmpty()
                            val cid = first?.optJSONObject("navigationEndpoint")
                                ?.optJSONObject("browseEndpoint")
                                ?.optString("browseId").orEmpty()
                            val avatarThumb = pickThumb(
                                node.optJSONObject("channelThumbnailSupportedRenderers")
                                    ?.optJSONObject("channelThumbnailWithLinkRenderer")
                                    ?.optJSONObject("thumbnail")
                            ) ?: pickThumb(node.optJSONObject("channelThumbnail"))
                            if (cid.startsWith("UC") && title.isNotBlank()) {
                                addChannel(YouTubeChannelItem(channelId = cid, title = title, thumbnailUrl = avatarThumb))
                            }
                        }
                    }

                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i))
                    }
                }
            }
        }

        walk(root)
        return result.values.toList()
    }

    private fun extractChannelHeaderAvatar(root: JSONObject): String? {
        val header = root.optJSONObject("header") ?: return null
        val c4 = header.optJSONObject("c4TabbedHeaderRenderer")?.optJSONObject("avatar")
        val c4Url = c4?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        }?.trim()?.takeIf { it.isNotBlank() }
        if (c4Url != null) return if (c4Url.startsWith("//")) "https:$c4Url" else c4Url

        val pageAvatar = header.optJSONObject("pageHeaderRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("pageHeaderViewModel")
            ?.optJSONObject("image")
            ?.optJSONObject("decoratedAvatarViewModel")
            ?.optJSONObject("avatar")
            ?.optJSONObject("avatarViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
            ?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }?.trim()?.takeIf { it.isNotBlank() }
        return if (pageAvatar != null && pageAvatar.startsWith("//")) "https:$pageAvatar" else pageAvatar
    }

    private fun parseLockupViewModel(lockup: JSONObject): Pair<YouTubeVideoItem, Boolean>? {
        val contentType = lockup.optString("contentType")
        val isShort = contentType == "LOCKUP_CONTENT_TYPE_SHORT"
        val isVideo = contentType == "LOCKUP_CONTENT_TYPE_VIDEO"

        val tapCommand = lockup.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")

        val videoId = tapCommand?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: tapCommand?.optJSONObject("reelWatchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: lockup.optString("contentId").takeIf { it.isNotBlank() && (isVideo || isShort) }
            ?: return null

        val lockupMeta = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val titleObj = lockupMeta?.optJSONObject("title")
        val title = titleObj?.optString("content")?.takeIf { it.isNotBlank() }
            ?: readText(titleObj).takeIf { it.isNotBlank() }
            ?: return null

        val partStrings = mutableListOf<String>()
        val rows = lockupMeta?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")
        if (rows != null) {
            for (i in 0 until rows.length()) {
                val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
                for (j in 0 until parts.length()) {
                    val textObj = parts.optJSONObject(j)?.optJSONObject("text")
                    val txt = textObj?.optString("content")?.takeIf { it.isNotBlank() }
                        ?: readText(textObj)
                    if (txt.isNotBlank()) partStrings.add(txt)
                }
            }
        }
        val channelName = partStrings.getOrNull(0) ?: if (isShort) "YouTube Shorts" else "YouTube"
        val subtitleMeta = partStrings.drop(1).joinToString(" • ")

        val thumbView = lockup.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
        val thumb = thumbView?.optJSONObject("image")
            ?.optJSONArray("sources")
            ?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }
            ?.takeIf { it.isNotBlank() }
            ?: tapCommand?.optJSONObject("reelWatchEndpoint")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
                ?.let { arr ->
                    if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
                }
                ?.takeIf { it.isNotBlank() }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        var durationText = ""
        var isLive = false
        val overlays = thumbView?.optJSONArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val ov = overlays.optJSONObject(i) ?: continue
                val badges = ov.optJSONObject("thumbnailBottomOverlayViewModel")?.optJSONArray("badges")
                    ?: ov.optJSONObject("thumbnailOverlayBadgeViewModel")?.optJSONArray("thumbnailBadges")
                    ?: continue
                for (j in 0 until badges.length()) {
                    val badgeVm = badges.optJSONObject(j)?.optJSONObject("thumbnailBadgeViewModel") ?: continue
                    val text = badgeVm.optString("text").trim()
                    val style = badgeVm.optString("badgeStyle")
                    if (style.contains("LIVE", ignoreCase = true) ||
                        text.equals("LIVE", ignoreCase = true) ||
                        text == "สด"
                    ) {
                        isLive = true
                        durationText = "LIVE"
                    } else if (text.isNotBlank() && durationText.isBlank()) {
                        durationText = text
                    }
                }
            }
        }
        if (durationText.isBlank() && isShort) {
            durationText = "Shorts"
        }

        val item = YouTubeVideoItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            channelName = channelName,
            thumbnailUrl = thumb,
            durationSeconds = parseDurationTextToSeconds(durationText),
            isLive = isLive,
            durationText = durationText,
            subtitleMeta = subtitleMeta
        )
        return item to isShort
    }

    private fun formatDurationSeconds(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
    }

    private fun parseTileRenderer(tile: JSONObject): YouTubeVideoItem? {
        val watchVideoId = tile.optJSONObject("onSelectCommand")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: tile.optString("contentId").takeIf {
                it.isNotBlank() && tile.optString("contentType") == "TILE_CONTENT_TYPE_VIDEO"
            }
            ?: return null

        val header = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
        val thumb = header?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            } ?: "https://i.ytimg.com/vi/$watchVideoId/hqdefault.jpg"

        var durationText = ""
        var isLive = false
        val overlays = header?.optJSONArray("thumbnailOverlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val timeStatus = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
                if (timeStatus != null) {
                    val style = timeStatus.optString("style")
                    val text = readText(timeStatus.optJSONObject("text"))
                    if (style.equals("LIVE", true) || text.equals("LIVE", true) || text == "สด") {
                        isLive = true
                        durationText = "LIVE"
                    } else if (text.isNotBlank()) {
                        durationText = text
                    }
                }
            }
        }

        val metadata = tile.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
        val title = readText(metadata?.optJSONObject("title")).ifBlank { return null }

        val lines = metadata?.optJSONArray("lines")
        val lineStrings = mutableListOf<String>()
        if (lines != null) {
            for (i in 0 until lines.length()) {
                val items = lines.optJSONObject(i)
                    ?.optJSONObject("lineRenderer")
                    ?.optJSONArray("items")
                if (items != null) {
                    val sb = StringBuilder()
                    for (j in 0 until items.length()) {
                        val t = readText(items.optJSONObject(j)?.optJSONObject("lineItemRenderer")?.optJSONObject("text"))
                        if (t.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append(" ")
                            sb.append(t)
                        }
                    }
                    if (sb.isNotEmpty()) lineStrings.add(sb.toString())
                }
            }
        }

        val channelName = lineStrings.getOrNull(0) ?: "YouTube"
        val subtitleMeta = lineStrings.drop(1).joinToString(" • ")

        return YouTubeVideoItem(
            url = "https://www.youtube.com/watch?v=$watchVideoId",
            title = title,
            channelName = channelName,
            thumbnailUrl = thumb,
            durationSeconds = parseDurationTextToSeconds(durationText),
            isLive = isLive,
            durationText = durationText,
            subtitleMeta = subtitleMeta
        )
    }

    private fun parseVideoRenderer(vr: JSONObject): YouTubeVideoItem? {
        val videoId = vr.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(vr.optJSONObject("title")).ifBlank { return null }
        val channelName = readText(vr.optJSONObject("ownerText"))
            .ifBlank { readText(vr.optJSONObject("shortBylineText")) }
            .ifBlank { readText(vr.optJSONObject("longBylineText")) }
            .ifBlank { "YouTube" }
        val channelId = extractBrowseIdFromRuns(vr.optJSONObject("ownerText"))
            .ifBlank { extractBrowseIdFromRuns(vr.optJSONObject("shortBylineText")) }
            .ifBlank { extractBrowseIdFromRuns(vr.optJSONObject("longBylineText")) }
        val thumb = vr.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val lengthText = readText(vr.optJSONObject("lengthText"))
        val viewText = readText(vr.optJSONObject("shortViewCountText"))
            .ifBlank { readText(vr.optJSONObject("viewCountText")) }
        val timeText = readText(vr.optJSONObject("publishedTimeText"))
        val subtitleMeta = listOf(viewText, timeText).filter { it.isNotBlank() }.joinToString(" • ")
        val isLive = lengthText.isBlank() && (
            vr.toString().contains("\"style\":\"LIVE\"") ||
                vr.toString().contains("BADGE_STYLE_TYPE_LIVE_NOW")
            )

        return YouTubeVideoItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            channelName = channelName,
            thumbnailUrl = thumb,
            durationSeconds = parseDurationTextToSeconds(lengthText),
            isLive = isLive,
            durationText = if (isLive) "LIVE" else lengthText,
            subtitleMeta = subtitleMeta,
            channelId = channelId
        )
    }

    private fun parseDurationTextToSeconds(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
    }

    private fun extractBrowseIdFromRuns(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return ""
        for (i in 0 until runs.length()) {
            val bid = runs.optJSONObject(i)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                ?.takeIf { it.startsWith("UC") }
            if (bid != null) return bid
        }
        return ""
    }

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseHeight(resolution: String): Int {
        return Regex("""(\d+)""").find(resolution)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun isAv1Codec(codec: String?): Boolean {
        val c = codec?.lowercase().orEmpty()
        return c.startsWith("av01") || c.contains("av1")
    }

    private fun codecPriority(codec: String?, format: MediaFormat?): Int {
        val c = codec?.lowercase().orEmpty()
        return when {
            c.startsWith("avc") || c.contains("h264") -> 4
            c.startsWith("vp9") || c.startsWith("vp09") -> 3
            c.startsWith("vp8") -> 2
            format == MediaFormat.MPEG_4 && !isAv1Codec(c) -> 2
            isAv1Codec(c) -> 0
            else -> 1
        }
    }

    fun saveWatchProgress(videoUrl: String, positionMs: Long, durationMs: Long, isLive: Boolean) {
        if (isLive || videoUrl.isBlank()) return
        val key = extractVideoId(videoUrl) ?: videoUrl
        val isCompleted = durationMs > 20_000L && positionMs >= durationMs - 12_000L
        if (!isCompleted && positionMs < 4_000L) return

        synchronized(watchProgressLock) {
            val map = loadWatchProgressMapLocked().toMutableMap()
            if (isCompleted) {
                map.remove(key)
            } else {
                map[key] = WatchProgressEntry(
                    videoId = key,
                    positionMs = positionMs,
                    durationMs = durationMs.coerceAtLeast(0L),
                    updatedAt = System.currentTimeMillis()
                )
                if (map.size > MAX_WATCH_PROGRESS) {
                    val trimmed = map.entries
                        .sortedByDescending { it.value.updatedAt }
                        .take(MAX_WATCH_PROGRESS)
                    map.clear()
                    trimmed.forEach { map[it.key] = it.value }
                }
            }
            saveWatchProgressMapLocked(map)
            _watchProgressMap.value = map
        }
    }

    fun getResumePositionMs(videoUrl: String): Long {
        if (videoUrl.isBlank()) return 0L
        val key = extractVideoId(videoUrl) ?: videoUrl
        val entry = _watchProgressMap.value[key] ?: return 0L
        if (entry.positionMs < 4_000L) return 0L
        if (entry.durationMs > 20_000L && entry.positionMs >= entry.durationMs - 12_000L) return 0L
        return entry.positionMs
    }

    fun clearWatchProgress(videoUrl: String) {
        if (videoUrl.isBlank()) return
        val key = extractVideoId(videoUrl) ?: videoUrl
        synchronized(watchProgressLock) {
            val map = loadWatchProgressMapLocked().toMutableMap()
            if (map.remove(key) != null) {
                saveWatchProgressMapLocked(map)
                _watchProgressMap.value = map
            }
        }
    }

    private fun loadWatchProgressMapLocked(): Map<String, WatchProgressEntry> {
        val raw = ytPrefs.getString(KEY_WATCH_PROGRESS_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val result = linkedMapOf<String, WatchProgressEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("videoId")
                if (id.isBlank()) continue
                result[id] = WatchProgressEntry(
                    videoId = id,
                    positionMs = obj.optLong("positionMs", 0L),
                    durationMs = obj.optLong("durationMs", 0L),
                    updatedAt = obj.optLong("updatedAt", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveWatchProgressMapLocked(map: Map<String, WatchProgressEntry>) {
        val arr = JSONArray()
        map.values.sortedByDescending { it.updatedAt }.take(MAX_WATCH_PROGRESS).forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("videoId", entry.videoId)
                    put("positionMs", entry.positionMs)
                    put("durationMs", entry.durationMs)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        ytPrefs.edit().putString(KEY_WATCH_PROGRESS_JSON, arr.toString()).apply()
    }

    fun recordLocalWatchHistory(video: YouTubeVideoItem) {
        if (video.url.isBlank() || video.title.isBlank()) return
        val key = extractVideoId(video.url) ?: video.url
        synchronized(localHistoryLock) {
            val current = loadLocalWatchHistoryLocked()
            val updated = buildList {
                add(video)
                current.filterNot { (extractVideoId(it.url) ?: it.url) == key }
                    .take(MAX_LOCAL_WATCH_HISTORY - 1)
                    .forEach { add(it) }
            }
            saveLocalWatchHistoryLocked(updated)
        }
    }

    fun loadLocalWatchHistory(): List<YouTubeVideoItem> {
        synchronized(localHistoryLock) {
            return loadLocalWatchHistoryLocked()
        }
    }

    private fun loadLocalWatchHistoryLocked(): List<YouTubeVideoItem> {
        val raw = ytPrefs.getString(KEY_LOCAL_WATCH_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    val title = obj.optString("title")
                    if (url.isBlank() || title.isBlank()) continue
                    add(
                        YouTubeVideoItem(
                            url = url,
                            title = title,
                            channelName = obj.optString("channelName", "YouTube"),
                            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                            durationSeconds = obj.optLong("durationSeconds", 0L),
                            viewCount = obj.optLong("viewCount", 0L),
                            isLive = obj.optBoolean("isLive", false),
                            durationText = obj.optString("durationText"),
                            subtitleMeta = obj.optString("subtitleMeta"),
                            channelId = obj.optString("channelId")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocalWatchHistoryLocked(items: List<YouTubeVideoItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("url", item.url)
                    put("title", item.title)
                    put("channelName", item.channelName)
                    put("thumbnailUrl", item.thumbnailUrl.orEmpty())
                    put("durationSeconds", item.durationSeconds)
                    put("viewCount", item.viewCount)
                    put("isLive", item.isLive)
                    put("durationText", item.durationText)
                    put("subtitleMeta", item.subtitleMeta)
                    put("channelId", item.channelId)
                }
            )
        }
        ytPrefs.edit().putString(KEY_LOCAL_WATCH_HISTORY, arr.toString()).apply()
    }

    suspend fun ensurePlaybackTracking(videoUrl: String, existing: YouTubePlaybackTracking?): YouTubePlaybackTracking? =
        withContext(Dispatchers.IO) {
            if (existing != null && (existing.playbackUrl.isNotBlank() || existing.watchtimeUrl.isNotBlank())) {
                return@withContext existing
            }
            val token = authManager.getValidAccessToken() ?: return@withContext null
            val videoId = extractVideoId(videoUrl) ?: return@withContext null
            val visitorData = authManager.getVisitorData()

            // Try TV_AUTH first (bound directly to user's TV OAuth token), then ANDROID fallback
            val tvTracking = runCatching {
                val sigTs = runCatching { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }.getOrNull()
                val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                    put("videoId", videoId)
                    attachPlaybackContext(sigTs)
                }
                val json = postInnerTube(
                    url = "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}",
                    payload = payload,
                    accessToken = token
                )
                extractPlaybackTrackingFromJson(videoId, json)
            }.getOrNull()
            if (tvTracking != null) return@withContext tvTracking

            runCatching {
                val json = fetchCustomPlayerClient(
                    videoId = videoId,
                    clientName = "ANDROID",
                    clientVersion = "20.10.38",
                    headerClientId = "3",
                    userAgent = ANDROID_USER_AGENT,
                    visitorData = visitorData,
                    signatureTimestamp = null,
                    clientFields = {
                        put("osName", "Android")
                        put("osVersion", "14")
                        put("androidSdkVersion", 34)
                    }
                )
                extractPlaybackTrackingFromJson(videoId, json)
            }.getOrNull()
        }

    private fun extractPlaybackTrackingFromJson(videoId: String, playerJson: JSONObject): YouTubePlaybackTracking? {
        val trackingObj = playerJson.optJSONObject("playbackTracking") ?: return null
        val playbackUrl = trackingObj.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.takeIf { it.isNotBlank() }
        val watchtimeUrl = trackingObj.optJSONObject("videostatsWatchtimeUrl")?.optString("baseUrl")?.takeIf { it.isNotBlank() }
        if (playbackUrl == null && watchtimeUrl == null) return null
        val lengthSec = playerJson.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        return YouTubePlaybackTracking(
            videoId = videoId,
            playbackUrl = playbackUrl.orEmpty(),
            watchtimeUrl = watchtimeUrl.orEmpty(),
            cpn = generateCpn(),
            lengthSeconds = lengthSec
        )
    }

    suspend fun sendPlaybackPing(tracking: YouTubePlaybackTracking) = withContext(Dispatchers.IO) {
        if (tracking.playbackUrl.isBlank()) return@withContext
        val token = authManager.getValidAccessToken() ?: return@withContext
        val sep = if (tracking.playbackUrl.contains("?")) "&" else "?"
        val url = "${tracking.playbackUrl}${sep}cpn=${tracking.cpn}&ver=2&cmt=0"
        sendStatsRequest(url, token)
    }

    suspend fun sendWatchtimePing(
        tracking: YouTubePlaybackTracking,
        startSec: Long,
        endSec: Long,
        state: String,
        isFinal: Boolean
    ) = withContext(Dispatchers.IO) {
        if (tracking.watchtimeUrl.isBlank()) return@withContext
        val token = authManager.getValidAccessToken() ?: return@withContext
        val safeStart = startSec.coerceAtLeast(0L)
        val safeEnd = endSec.coerceAtLeast(safeStart)
        val sep = if (tracking.watchtimeUrl.contains("?")) "&" else "?"
        val finalPart = if (isFinal) "&final=1" else ""
        val url = "${tracking.watchtimeUrl}${sep}cpn=${tracking.cpn}&ver=2&st=$safeStart&et=$safeEnd&cmt=$safeEnd&state=$state$finalPart"
        sendStatsRequest(url, token)
    }

    private fun sendStatsRequest(url: String, accessToken: String) {
        runCatching {
            val ua = if (url.contains("c=TVHTML5", ignoreCase = true)) {
                SmartTubeAuthManager.TV_USER_AGENT
            } else {
                ANDROID_USER_AGENT
            }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            probeClient.newCall(req).execute().close()
        }
    }

    private fun generateCpn(): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
        return buildString(16) {
            repeat(16) {
                append(chars[random.nextInt(chars.length)])
            }
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val INITIAL_PREFETCH_TARGET = 40
        private const val MAX_LOCAL_WATCH_HISTORY = 100
        private const val MAX_WATCH_PROGRESS = 200
        private const val KEY_LOCAL_WATCH_HISTORY = "local_watch_history_json"
        private const val KEY_WATCH_PROGRESS_JSON = "watch_progress_v1_json"
        private const val KEY_VISIONOS_VISITOR_DATA = "visionos_visitor_data"
        private const val VISIONOS_USER_AGENT =
            "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; TH)"
        private const val IOS_USER_AGENT =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_1 like Mac OS X)"
        private const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.71.26 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_KIDS_USER_AGENT =
            "com.google.android.apps.youtube.kids/9.45.0 (Linux; U; Android 14) gzip"
        private const val ANDROID_USER_AGENT =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val MWEB_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val SAFARI_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Safari/605.1.15"

        fun userAgentForClient(sourceClient: String, fallbackUrl: String): String {
            return when (sourceClient) {
                "VISIONOS" -> VISIONOS_USER_AGENT
                "ANDROID" -> ANDROID_USER_AGENT
                "ANDROID_VR" -> ANDROID_VR_USER_AGENT
                "ANDROID_KIDS" -> ANDROID_KIDS_USER_AGENT
                "IOS" -> IOS_USER_AGENT
                "TV_AUTH", "TV_GUEST", "TV_EMBED" -> SmartTubeAuthManager.TV_USER_AGENT
                "MWEB" -> MWEB_USER_AGENT
                "WEB_SAFARI" -> SAFARI_USER_AGENT
                else -> userAgentForStreamUrl(fallbackUrl)
            }
        }

        fun userAgentForStreamUrl(url: String): String {
            return when {
                url.contains("c=VISIONOS", ignoreCase = true) || url.contains("/c/VISIONOS/", ignoreCase = true) -> VISIONOS_USER_AGENT
                url.contains("c=IOS", ignoreCase = true) || url.contains("/c/IOS/", ignoreCase = true) -> IOS_USER_AGENT
                url.contains("c=ANDROID_KIDS", ignoreCase = true) || url.contains("/c/ANDROID_KIDS/", ignoreCase = true) -> ANDROID_KIDS_USER_AGENT
                url.contains("c=ANDROID_VR", ignoreCase = true) || url.contains("/c/ANDROID_VR/", ignoreCase = true) -> ANDROID_VR_USER_AGENT
                url.contains("c=ANDROID", ignoreCase = true) || url.contains("/c/ANDROID/", ignoreCase = true) -> ANDROID_USER_AGENT
                url.contains("c=TVHTML5", ignoreCase = true) || url.contains("/c/TVHTML5/", ignoreCase = true) -> SmartTubeAuthManager.TV_USER_AGENT
                url.contains("c=MWEB", ignoreCase = true) || url.contains("/c/MWEB/", ignoreCase = true) -> MWEB_USER_AGENT
                url.contains("manifest.googlevideo.com", ignoreCase = true) -> SAFARI_USER_AGENT
                else -> DownloaderImpl.USER_AGENT
            }
        }
    }
}
