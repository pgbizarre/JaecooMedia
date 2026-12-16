package com.jaecoo.gmaps.music

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit

class YouTubeMusicRepository(
    context: Context,
    private val authManager: SmartTubeAuthManager
) {
    private val prefs = context.applicationContext.getSharedPreferences("gmaps_music_prefs", Context.MODE_PRIVATE)
    private val historyLock = Any()
    private val visionOsVisitorLock = Any()
    private val random = SecureRandom()

    @Volatile
    private var visionOsVisitorData: String? = null

    private val client = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val probeClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadHomeMusic(genreQuery: String? = null): Result<List<MusicTrackItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!genreQuery.isNullOrBlank()) {
                    return@runCatching searchMusic(genreQuery).getOrThrow()
                }
                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                val feed = runCatching {
                    fetchBrowse("FEtopics_music", token, visitorData)
                }.getOrDefault(emptyList())
                if (feed.isNotEmpty()) return@runCatching feed
                searchMusic("เพลงฮิต ฟังต่อเนื่อง").getOrDefault(emptyList())
            }
        }

    suspend fun loadLibraryMusic(): Result<List<MusicTrackItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val local = loadLocalHistory()
                val token = authManager.getValidAccessToken()
                if (token.isNullOrBlank()) {
                    return@runCatching local
                }
                val visitorData = authManager.getVisitorData()
                val history = runCatching { fetchBrowse("FEhistory", token, visitorData) }.getOrDefault(emptyList())
                val subs = runCatching { fetchBrowse("FEsubscriptions", token, visitorData) }.getOrDefault(emptyList())
                (local + history + subs).distinctBy { extractVideoId(it.url) ?: it.url }
            }
        }

    suspend fun searchMusic(query: String): Result<List<MusicTrackItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = query.trim()
                if (trimmed.isBlank()) return@runCatching emptyList()

                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    if (isPlaylistUrl(trimmed)) {
                        val (_, plTracks) = loadPlaylistTracks(trimmed).getOrThrow()
                        return@runCatching plTracks
                    }
                    val normalizedUrl = normalizeMusicUrl(trimmed)
                    val info = StreamInfo.getInfo(ServiceList.YouTube, normalizedUrl)
                    return@runCatching listOf(
                        MusicTrackItem(
                            url = info.url,
                            title = info.name,
                            artist = info.uploaderName ?: "YouTube Music",
                            thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url,
                            durationSeconds = info.duration,
                            durationText = if (info.duration > 0) formatDurationSeconds(info.duration) else "",
                            isLive = info.streamType == StreamType.LIVE_STREAM ||
                                info.streamType == StreamType.AUDIO_LIVE_STREAM
                        )
                    )
                }

                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                val itItems = runCatching {
                    val payload = buildTvContextJson(token == null, visitorData).apply {
                        put("query", trimmed)
                    }
                    val json = postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/search?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = token
                    )
                    extractTracksFromJson(json)
                }.getOrDefault(emptyList())

                if (itItems.isNotEmpty()) return@runCatching itItems

                val qh = ServiceList.YouTube.searchQHFactory.fromQuery(trimmed)
                val searchInfo = SearchInfo.getInfo(ServiceList.YouTube, qh)
                searchInfo.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { mapStreamInfoItem(it) }
            }
        }

    suspend fun loadPlaylists(query: String? = null): Result<List<MusicPlaylistItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = query?.trim().orEmpty()
                if (trimmed.isNotBlank() && extractPlaylistId(trimmed) != null) {
                    val (plItem, plTracks) = loadPlaylistTracks(trimmed).getOrThrow()
                    val pid = extractPlaylistId(trimmed)!!
                    return@runCatching listOf(
                        plItem ?: MusicPlaylistItem(
                            playlistId = pid,
                            url = normalizePlaylistUrl(pid),
                            title = "เพลย์ลิสต์ ($pid)",
                            author = "YouTube Music",
                            thumbnailUrl = plTracks.firstOrNull()?.thumbnailUrl,
                            trackCountText = "${plTracks.size} เพลง"
                        )
                    )
                }

                val collected = linkedMapOf<String, MusicPlaylistItem>()
                fun addAll(items: List<MusicPlaylistItem>) {
                    items.forEach { p ->
                        if (!collected.containsKey(p.playlistId)) {
                            collected[p.playlistId] = p
                        }
                    }
                }

                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()

                if (trimmed.isBlank()) {
                    // 1) User's own / saved playlists when signed in
                    if (!token.isNullOrBlank()) {
                        listOf("FElibrary", "FEplaylist_aggregation").forEach { bid ->
                            runCatching {
                                val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                                    put("browseId", bid)
                                }
                                val json = postInnerTube(
                                    url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                                    payload = payload,
                                    accessToken = token
                                )
                                addAll(extractPlaylistsFromJson(json))
                            }
                        }
                    }
                    // 2) Popular Thai & driving music playlists fallback
                    val searchQuery = "playlist เพลงฮิต ฟังต่อเนื่อง"
                    addAll(searchPlaylistsViaInnerTube(searchQuery, token, visitorData))
                    if (collected.isEmpty()) {
                        addAll(searchPlaylistsViaNewPipe(searchQuery))
                    }
                } else {
                    addAll(searchPlaylistsViaInnerTube(trimmed, token, visitorData))
                    if (collected.isEmpty()) {
                        addAll(searchPlaylistsViaNewPipe(trimmed))
                    }
                }

                collected.values.toList()
            }
        }

    suspend fun loadPlaylistTracks(
        playlistUrlOrId: String
    ): Result<Pair<MusicPlaylistItem?, List<MusicTrackItem>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pid = extractPlaylistId(playlistUrlOrId)
                    ?: playlistUrlOrId.trim().takeIf { it.matches(Regex("[A-Za-z0-9_-]{10,}")) }
                    ?: error("ไม่พบรหัสเพลย์ลิสต์ในลิงก์นี้")
                val normalizedUrl = normalizePlaylistUrl(pid)

                // 1) Try InnerTube browse VL<playlistId> first if signed in (supports personal/private playlists)
                val token = authManager.getValidAccessToken()
                val visitorData = authManager.getVisitorData()
                if (!token.isNullOrBlank()) {
                    val tvTracks = runCatching {
                        val payload = buildTvContextJson(isGuest = false, visitorData = visitorData).apply {
                            put("browseId", if (pid.startsWith("VL")) pid else "VL$pid")
                        }
                        val json = postInnerTube(
                            url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                            payload = payload,
                            accessToken = token
                        )
                        extractTracksFromJson(json)
                    }.getOrDefault(emptyList())
                    if (tvTracks.isNotEmpty()) {
                        val item = MusicPlaylistItem(
                            playlistId = pid,
                            url = normalizedUrl,
                            title = "เพลย์ลิสต์",
                            author = "YouTube Music",
                            thumbnailUrl = tvTracks.firstOrNull()?.thumbnailUrl,
                            trackCountText = "${tvTracks.size} เพลง"
                        )
                        return@runCatching item to tvTracks
                    }
                }

                // 2) Public playlists via NewPipeExtractor PlaylistInfo (clean title, author, and up to 100 tracks)
                val npAttempt = runCatching {
                    val info = PlaylistInfo.getInfo(ServiceList.YouTube, normalizedUrl)
                    val list = mutableListOf<MusicTrackItem>()
                    info.relatedItems.filterIsInstance<StreamInfoItem>().forEach {
                        list.add(mapStreamInfoItem(it))
                    }
                    var page = info.nextPage
                    var hops = 0
                    while (page != null && list.size < 100 && hops < 3) {
                        val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, normalizedUrl, page)
                        more.items.filterIsInstance<StreamInfoItem>().forEach {
                            list.add(mapStreamInfoItem(it))
                        }
                        page = more.nextPage
                        hops++
                    }
                    val deduped = list.distinctBy { extractVideoId(it.url) ?: it.url }
                    val meta = MusicPlaylistItem(
                        playlistId = pid,
                        url = normalizedUrl,
                        title = info.name.ifBlank { "เพลย์ลิสต์" },
                        author = info.uploaderName ?: "YouTube Music",
                        thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url ?: deduped.firstOrNull()?.thumbnailUrl,
                        trackCountText = if (info.streamCount > 0) "${info.streamCount} เพลง" else "${deduped.size} เพลง"
                    )
                    meta to deduped
                }.getOrNull()

                if (npAttempt != null && npAttempt.second.isNotEmpty()) {
                    return@runCatching npAttempt
                }

                // 3) Final fallback: guest InnerTube browse VL<playlistId>
                val guestTracks = runCatching {
                    val payload = buildTvContextJson(isGuest = true, visitorData = visitorData).apply {
                        put("browseId", if (pid.startsWith("VL")) pid else "VL$pid")
                    }
                    val json = postInnerTube(
                        url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
                        payload = payload,
                        accessToken = null
                    )
                    extractTracksFromJson(json)
                }.getOrDefault(emptyList())

                if (guestTracks.isEmpty()) {
                    error("ไม่พบเพลงในเพลย์ลิสต์นี้ (อาจเป็นเพลย์ลิสต์ส่วนตัว — ลอง Login ด้วย TV Code ก่อน)")
                }
                MusicPlaylistItem(
                    playlistId = pid,
                    url = normalizedUrl,
                    title = "เพลย์ลิสต์",
                    author = "YouTube Music",
                    thumbnailUrl = guestTracks.firstOrNull()?.thumbnailUrl,
                    trackCountText = "${guestTracks.size} เพลง"
                ) to guestTracks
            }
        }

    private fun searchPlaylistsViaInnerTube(
        query: String,
        accessToken: String?,
        visitorData: String?
    ): List<MusicPlaylistItem> {
        return runCatching {
            val payload = buildTvContextJson(accessToken == null, visitorData).apply {
                put("query", query)
                put("params", "EgIQAw%3D%3D")
            }
            val json = postInnerTube(
                url = "https://www.youtube.com/youtubei/v1/search?key=${SmartTubeAuthManager.API_KEY}",
                payload = payload,
                accessToken = accessToken
            )
            extractPlaylistsFromJson(json)
        }.getOrDefault(emptyList())
    }

    private fun searchPlaylistsViaNewPipe(query: String): List<MusicPlaylistItem> {
        return runCatching {
            val qh = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf("playlists"), "")
            val searchInfo = SearchInfo.getInfo(ServiceList.YouTube, qh)
            searchInfo.relatedItems
                .filterIsInstance<PlaylistInfoItem>()
                .mapNotNull { pl ->
                    val pid = extractPlaylistId(pl.url) ?: return@mapNotNull null
                    MusicPlaylistItem(
                        playlistId = pid,
                        url = normalizePlaylistUrl(pid),
                        title = pl.name,
                        author = pl.uploaderName ?: "YouTube Music",
                        thumbnailUrl = pl.thumbnails.maxByOrNull { it.width }?.url,
                        trackCountText = if (pl.streamCount > 0) "${pl.streamCount} เพลง" else ""
                    )
                }
        }.getOrDefault(emptyList())
    }

    suspend fun loadRelatedTracks(trackUrl: String): List<MusicTrackItem> =
        withContext(Dispatchers.IO) {
            val videoId = extractVideoId(trackUrl) ?: return@withContext emptyList()
            val token = authManager.getValidAccessToken()
            val visitorData = authManager.getVisitorData()
            runCatching {
                val payload = buildTvContextJson(token == null, visitorData).apply {
                    put("videoId", videoId)
                }
                val json = postInnerTube(
                    url = "https://www.youtube.com/youtubei/v1/next?key=${SmartTubeAuthManager.API_KEY}",
                    payload = payload,
                    accessToken = token
                )
                extractTracksFromJson(json).filter {
                    val id = extractVideoId(it.url)
                    it.url.isNotBlank() && id != videoId
                }
            }.getOrDefault(emptyList())
        }

    suspend fun extractPlayableStream(trackUrl: String): Result<ExtractedMusicStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalized = normalizeMusicUrl(trackUrl)
                val videoId = extractVideoId(normalized)

                if (videoId != null) {
                    val innerTubeResult = resolveInnerTubeMusic(videoId, normalized)
                    if (innerTubeResult != null) {
                        val related = loadRelatedTracks(normalized)
                        return@runCatching innerTubeResult.copy(relatedTracks = related)
                    }
                }

                // Fallback to NewPipeExtractor
                val info = StreamInfo.getInfo(ServiceList.YouTube, normalized)
                val track = MusicTrackItem(
                    url = info.url,
                    title = info.name,
                    artist = info.uploaderName ?: "YouTube Music",
                    thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url,
                    durationSeconds = info.duration,
                    durationText = if (info.duration > 0) formatDurationSeconds(info.duration) else "",
                    isLive = info.streamType == StreamType.LIVE_STREAM ||
                        info.streamType == StreamType.AUDIO_LIVE_STREAM
                )

                val options = mutableListOf<MusicStreamOption>()
                val bestAudio = info.audioStreams
                    .filter { it.isUrl && it.content.isNotBlank() }
                    .sortedByDescending { it.averageBitrate }
                    .firstOrNull()

                val progressive = info.videoStreams
                    .filter { it.isUrl && it.content.isNotBlank() && !isAv1Codec(it.codec) }
                    .sortedByDescending { it.height }

                if (track.isLive && !info.hlsUrl.isNullOrBlank()) {
                    options.add(
                        MusicStreamOption(
                            label = "Live (HLS)",
                            height = 720,
                            streamUrl = info.hlsUrl!!,
                            isHls = true,
                            userAgent = SAFARI_USER_AGENT
                        )
                    )
                }

                progressive.forEach { vs ->
                    options.add(
                        MusicStreamOption(
                            label = "${vs.height}p",
                            height = vs.height,
                            streamUrl = vs.content,
                            audioOnlyUrl = bestAudio?.content,
                            isHls = false,
                            userAgent = DownloaderImpl.USER_AGENT
                        )
                    )
                }

                if (bestAudio != null && options.isEmpty()) {
                    options.add(
                        MusicStreamOption(
                            label = "Audio",
                            height = 0,
                            streamUrl = bestAudio.content,
                            audioOnlyUrl = bestAudio.content,
                            isHls = false,
                            userAgent = DownloaderImpl.USER_AGENT
                        )
                    )
                }

                if (options.isEmpty()) {
                    error("ไม่พบสตรีมเพลงที่เล่นได้")
                }

                val related = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .map { mapStreamInfoItem(it) }
                    .filter { it.url != info.url && it.url.isNotBlank() }

                ExtractedMusicStream(
                    track = track,
                    options = options,
                    relatedTracks = related,
                    sourceClient = "NEWPIPE"
                )
            }
        }

    fun recordLocalHistory(track: MusicTrackItem) {
        if (track.url.isBlank() || track.title.isBlank()) return
        val key = extractVideoId(track.url) ?: track.url
        synchronized(historyLock) {
            val existing = loadLocalHistory().filterNot {
                (extractVideoId(it.url) ?: it.url) == key
            }
            val updated = (listOf(track) + existing).take(MAX_HISTORY)
            val arr = JSONArray()
            updated.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("url", t.url)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("thumb", t.thumbnailUrl ?: "")
                        put("durSec", t.durationSeconds)
                        put("durText", t.durationText)
                        put("meta", t.subtitleMeta)
                        put("isLive", t.isLive)
                    }
                )
            }
            prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
        }
    }

    fun loadLocalHistory(): List<MusicTrackItem> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<MusicTrackItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url")
                val title = o.optString("title")
                if (url.isBlank() || title.isBlank()) continue
                list.add(
                    MusicTrackItem(
                        url = url,
                        title = title,
                        artist = o.optString("artist", "YouTube Music"),
                        thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() },
                        durationSeconds = o.optLong("durSec", 0L),
                        durationText = o.optString("durText"),
                        subtitleMeta = o.optString("meta"),
                        isLive = o.optBoolean("isLive", false)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private suspend fun resolveInnerTubeMusic(videoId: String, originalUrl: String): ExtractedMusicStream? {
        val token = authManager.getValidAccessToken()
        val fastVd = authManager.getCachedVisitorDataOnly()

        suspend fun tryCandidate(label: String, call: () -> JSONObject): ExtractedMusicStream? {
            val json = runCatching(call).getOrNull() ?: return null
            val status = json.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
            val sd = json.optJSONObject("streamingData") ?: return null
            if (status != "OK" || !hasAnyStreamEntry(sd)) return null
            val parsed = parseInnerTubePlayerJson(videoId, json, label) ?: return null
            val first = parsed.options.firstOrNull() ?: return null
            val probeTarget = first.audioOnlyUrl?.takeIf { it.isNotBlank() } ?: first.streamUrl
            if (label != "VISIONOS" && !probeStreamPlayable(probeTarget, first.isHls, first.userAgent)) {
                return null
            }
            return parsed
        }

        // Order optimized for fast, ad-free music playback without PoToken blocks
        tryCandidate("VISIONOS") { fetchVisionOsPlayerClient(videoId) }?.let { return it }

        if (!token.isNullOrBlank()) {
            val tvVd = authManager.getVisitorData() ?: fastVd
            tryCandidate("TV_AUTH") {
                val payload = buildTvContextJson(isGuest = false, visitorData = tvVd).apply {
                    put("videoId", videoId)
                }
                postInnerTube(
                    url = "https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}",
                    payload = payload,
                    accessToken = token
                )
            }?.let { return it }
        }

        tryCandidate("ANDROID_VR") {
            fetchCustomPlayerClient(
                videoId = videoId,
                clientName = "ANDROID_VR",
                clientVersion = "1.71.26",
                headerClientId = "28",
                userAgent = ANDROID_VR_USER_AGENT,
                visitorData = fastVd
            ) {
                put("deviceMake", "Oculus")
                put("deviceModel", "Quest 3")
                put("osName", "Android")
                put("osVersion", "12L")
                put("androidSdkVersion", 32)
            }
        }?.let { return it }

        tryCandidate("ANDROID") {
            fetchCustomPlayerClient(
                videoId = videoId,
                clientName = "ANDROID",
                clientVersion = "20.10.38",
                headerClientId = "3",
                userAgent = ANDROID_USER_AGENT,
                visitorData = fastVd
            ) {
                put("osName", "Android")
                put("osVersion", "14")
                put("androidSdkVersion", 34)
            }
        }?.let { return it }

        tryCandidate("IOS") {
            fetchCustomPlayerClient(
                videoId = videoId,
                clientName = "IOS",
                clientVersion = "20.10.4",
                headerClientId = "5",
                userAgent = IOS_USER_AGENT,
                visitorData = fastVd
            ) {
                put("deviceMake", "Apple")
                put("deviceModel", "iPhone16,2")
                put("osName", "iPhone")
                put("osVersion", "18.3.1.22D72")
            }
        }?.let { return it }

        return null
    }

    private fun parseInnerTubePlayerJson(
        videoId: String,
        playerJson: JSONObject,
        sourceClient: String
    ): ExtractedMusicStream? {
        val sd = playerJson.optJSONObject("streamingData") ?: return null
        val details = playerJson.optJSONObject("videoDetails")
        val title = details?.optString("title")?.takeIf { it.isNotBlank() } ?: "YouTube Music"
        val artist = details?.optString("author")?.takeIf { it.isNotBlank() } ?: "YouTube"
        val durationSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        val isLive = details?.optBoolean("isLive", false) == true ||
            (details?.optBoolean("isLiveContent", false) == true && durationSec == 0L)
        val thumb = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val track = MusicTrackItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            thumbnailUrl = thumb,
            durationSeconds = if (isLive) 0L else durationSec,
            durationText = if (isLive) "LIVE" else if (durationSec > 0) formatDurationSeconds(durationSec) else "",
            isLive = isLive
        )

        val ua = userAgentForClient(sourceClient)
        val options = mutableListOf<MusicStreamOption>()
        val hlsUrl = sd.optString("hlsManifestUrl").takeIf { it.isNotBlank() }

        if (isLive && !hlsUrl.isNullOrBlank()) {
            options.add(
                MusicStreamOption(
                    label = "Live (HLS)",
                    height = 720,
                    streamUrl = hlsUrl,
                    isHls = true,
                    userAgent = ua
                )
            )
            return ExtractedMusicStream(track, options, sourceClient = sourceClient)
        }

        val adaptive = sd.optJSONArray("adaptiveFormats") ?: JSONArray()
        val formats = sd.optJSONArray("formats") ?: JSONArray()

        // Find best audio-only stream (mp4a preferred for universal ExoPlayer hardware support)
        var bestAudioUrl: String? = null
        var bestAudioScore = -1
        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            if (!mime.startsWith("audio/") || !hasFormatUrlOrCipher(f)) continue
            val rank = if (mime.contains("mp4a", true) || mime.contains("audio/mp4", true)) 2 else 1
            val bitrate = f.optInt("bitrate", 0)
            val score = rank * 1_000_000 + bitrate
            if (score > bestAudioScore) {
                val url = resolveFormatUrl(videoId, f) ?: continue
                bestAudioScore = score
                bestAudioUrl = url
            }
        }

        // Progressive MP4 (includes video+audio, reliable across all clients including ANDROID/IOS)
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            if (isAv1Codec(mime) || !hasFormatUrlOrCipher(f)) continue
            val h = f.optInt("height", 360)
            val url = resolveFormatUrl(videoId, f) ?: continue
            options.add(
                MusicStreamOption(
                    label = "${h}p",
                    height = h,
                    streamUrl = url,
                    audioOnlyUrl = if (sourceClient == "ANDROID" || sourceClient == "IOS") null else bestAudioUrl,
                    isHls = false,
                    userAgent = ua
                )
            )
        }

        if (bestAudioUrl != null && options.isEmpty() && sourceClient != "ANDROID" && sourceClient != "IOS") {
            options.add(
                MusicStreamOption(
                    label = "Audio",
                    height = 0,
                    streamUrl = bestAudioUrl,
                    audioOnlyUrl = bestAudioUrl,
                    isHls = false,
                    userAgent = ua
                )
            )
        }

        if (!hlsUrl.isNullOrBlank() && options.none { it.isHls }) {
            options.add(
                MusicStreamOption(
                    label = "HLS",
                    height = 720,
                    streamUrl = hlsUrl,
                    isHls = true,
                    userAgent = ua
                )
            )
        }

        if (options.isEmpty()) return null
        return ExtractedMusicStream(track, options, sourceClient = sourceClient)
    }

    private fun fetchBrowse(browseId: String, accessToken: String?, visitorData: String?): List<MusicTrackItem> {
        val payload = buildTvContextJson(accessToken == null, visitorData).apply {
            put("browseId", browseId)
        }
        val json = postInnerTube(
            url = "https://www.youtube.com/youtubei/v1/browse?key=${SmartTubeAuthManager.API_KEY}",
            payload = payload,
            accessToken = accessToken
        )
        return extractTracksFromJson(json)
    }

    private fun fetchVisionOsPlayerClient(videoId: String): JSONObject {
        val vd = getOrFetchVisionOsVisitorData()
        val clientJson = JSONObject().apply {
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
            if (!vd.isNullOrBlank()) put("visitorData", vd)
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().put("client", clientJson))
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=${SmartTubeAuthManager.API_KEY}&prettyPrint=false")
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

    private fun getOrFetchVisionOsVisitorData(): String? {
        visionOsVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
        synchronized(visionOsVisitorLock) {
            visionOsVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
            val clientJson = JSONObject().apply {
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
            }
            val payload = JSONObject().put("context", JSONObject().put("client", clientJson))
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .header("User-Agent", VISIONOS_USER_AGENT)
                .header("X-YouTube-Client-Name", "101")
                .header("X-YouTube-Client-Version", "1.04")
                .header("X-Goog-Api-Format-Version", "2")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val fetched = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    JSONObject(body).optJSONObject("responseContext")?.optString("visitorData")
                        ?.takeIf { it.isNotBlank() }
                        ?: Regex(""""visitorData"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
                }
            }.getOrNull()
            if (!fetched.isNullOrBlank()) visionOsVisitorData = fetched
            return visionOsVisitorData
        }
    }

    private fun fetchCustomPlayerClient(
        videoId: String,
        clientName: String,
        clientVersion: String,
        headerClientId: String,
        userAgent: String,
        visitorData: String?,
        clientFields: JSONObject.() -> Unit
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
        val payload = JSONObject().apply {
            put("context", JSONObject().put("client", clientObj))
            put("videoId", videoId)
            put("racyCheckOk", true)
            put("contentCheckOk", true)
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

    private fun buildTvContextJson(isGuest: Boolean, visitorData: String?): JSONObject {
        val clientObj = JSONObject().apply {
            put("clientName", SmartTubeAuthManager.TV_CLIENT_NAME)
            put("clientVersion", SmartTubeAuthManager.TV_CLIENT_VERSION)
            put("clientScreen", "WATCH")
            put("hl", "th")
            put("gl", "TH")
            put("utcOffsetMinutes", 420)
            if (isGuest && !visitorData.isNullOrBlank()) put("visitorData", visitorData)
        }
        return JSONObject().apply {
            put(
                "context",
                JSONObject().put("client", clientObj)
            )
            put("racyCheckOk", true)
            put("contentCheckOk", true)
        }
    }

    private fun postInnerTube(url: String, payload: JSONObject, accessToken: String?): JSONObject {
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
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return JSONObject(body)
        }
    }

    private fun probeStreamPlayable(url: String, isHls: Boolean, ua: String): Boolean {
        if (url.isBlank()) return false
        return runCatching {
            val reqBuilder = Request.Builder().url(url).header("User-Agent", ua)
            if (!isHls) reqBuilder.header("Range", "bytes=0-1023")
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code == 200 || resp.code == 206
            }
        }.getOrDefault(false)
    }

    private fun extractTracksFromJson(root: JSONObject): List<MusicTrackItem> {
        val results = mutableListOf<MusicTrackItem>()
        val seenIds = mutableSetOf<String>()
        fun addTrack(t: MusicTrackItem?) {
            if (t == null) return
            val id = extractVideoId(t.url) ?: t.url
            if (seenIds.add(id)) results.add(t)
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("tileRenderer")?.let { addTrack(parseTileRenderer(it)) }
                    node.optJSONObject("videoRenderer")?.let { addTrack(parseVideoRenderer(it)) }
                    node.optJSONObject("gridVideoRenderer")?.let { addTrack(parseVideoRenderer(it)) }
                    node.optJSONObject("compactVideoRenderer")?.let { addTrack(parseVideoRenderer(it)) }
                    node.optJSONObject("lockupViewModel")?.let { addTrack(parseLockupViewModel(it)) }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k !in setOf("tileRenderer", "videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "lockupViewModel")) {
                            walk(node.opt(k))
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(root)
        return results
    }

    private fun extractPlaylistsFromJson(root: JSONObject): List<MusicPlaylistItem> {
        val results = mutableListOf<MusicPlaylistItem>()
        val seenIds = mutableSetOf<String>()
        fun addPl(item: MusicPlaylistItem?) {
            if (item == null || item.playlistId.isBlank()) return
            if (seenIds.add(item.playlistId)) results.add(item)
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("playlistRenderer")?.let { addPl(parsePlaylistRenderer(it)) }
                    node.optJSONObject("gridPlaylistRenderer")?.let { addPl(parsePlaylistRenderer(it)) }
                    node.optJSONObject("compactPlaylistRenderer")?.let { addPl(parsePlaylistRenderer(it)) }
                    node.optJSONObject("lockupViewModel")?.let { addPl(parseLockupPlaylist(it)) }
                    node.optJSONObject("tileRenderer")?.let { addPl(parseTilePlaylist(it)) }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k !in setOf("playlistRenderer", "gridPlaylistRenderer", "compactPlaylistRenderer", "lockupViewModel", "tileRenderer")) {
                            walk(node.opt(k))
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(root)
        return results
    }

    private fun parsePlaylistRenderer(pr: JSONObject): MusicPlaylistItem? {
        val pid = pr.optString("playlistId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(pr.optJSONObject("title")).ifBlank { return null }
        val author = readText(pr.optJSONObject("shortBylineText"))
            .ifBlank { readText(pr.optJSONObject("longBylineText")) }
            .ifBlank { "YouTube Music" }
        val count = readText(pr.optJSONObject("videoCountText"))
            .ifBlank { pr.optString("videoCount").takeIf { it.isNotBlank() }?.let { "$it เพลง" }.orEmpty() }
        val thumb = pr.optJSONArray("thumbnails")?.optJSONObject(0)
            ?.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            } ?: pr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        }
        return MusicPlaylistItem(
            playlistId = pid,
            url = normalizePlaylistUrl(pid),
            title = title,
            author = author,
            thumbnailUrl = thumb,
            trackCountText = count
        )
    }

    private fun parseLockupPlaylist(lockup: JSONObject): MusicPlaylistItem? {
        val contentType = lockup.optString("contentType")
        if (contentType != "LOCKUP_CONTENT_TYPE_PLAYLIST" && contentType != "LOCKUP_CONTENT_TYPE_ALBUM") {
            return null
        }
        val pid = lockup.optString("contentId").takeIf { it.isNotBlank() }
            ?: lockup.optJSONObject("rendererContext")?.optJSONObject("commandContext")
                ?.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
                ?.optJSONObject("watchEndpoint")?.optString("playlistId")?.takeIf { it.isNotBlank() }
            ?: return null
        val meta = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val titleObj = meta?.optJSONObject("title")
        val title = titleObj?.optString("content")?.takeIf { it.isNotBlank() }
            ?: readText(titleObj).takeIf { it.isNotBlank() } ?: return null
        val thumb = lockup.optJSONObject("contentImage")?.optJSONObject("collectionThumbnailViewModel")
            ?.optJSONObject("primaryThumbnail")?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")?.optJSONArray("sources")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }
        return MusicPlaylistItem(
            playlistId = pid,
            url = normalizePlaylistUrl(pid),
            title = title,
            author = "YouTube Music",
            thumbnailUrl = thumb
        )
    }

    private fun parseTilePlaylist(tile: JSONObject): MusicPlaylistItem? {
        if (tile.optString("contentType") != "TILE_CONTENT_TYPE_PLAYLIST") return null
        val pid = tile.optString("contentId").takeIf { it.isNotBlank() }
            ?: tile.optJSONObject("onSelectCommand")?.optJSONObject("browseEndpoint")
                ?.optString("browseId")?.removePrefix("VL")?.takeIf { it.isNotBlank() }
            ?: return null
        val title = readText(tile.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")?.optJSONObject("title"))
            .ifBlank { return null }
        val thumb = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
            }
        return MusicPlaylistItem(
            playlistId = pid,
            url = normalizePlaylistUrl(pid),
            title = title,
            author = "YouTube Music",
            thumbnailUrl = thumb
        )
    }

    private fun parseTileRenderer(tile: JSONObject): MusicTrackItem? {
        val videoId = tile.optJSONObject("onSelectCommand")?.optJSONObject("watchEndpoint")?.optString("videoId")
            ?.takeIf { it.isNotBlank() } ?: return null
        val header = tile.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
        val thumb = header?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val metadata = tile.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
        val title = readText(metadata?.optJSONObject("title")).ifBlank { return null }
        val artist = readText(
            metadata?.optJSONArray("lines")?.optJSONObject(0)?.optJSONObject("lineRenderer")
                ?.optJSONArray("items")?.optJSONObject(0)?.optJSONObject("lineItemRenderer")?.optJSONObject("text")
        ).ifBlank { "YouTube Music" }
        return MusicTrackItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            thumbnailUrl = thumb
        )
    }

    private fun parseVideoRenderer(vr: JSONObject): MusicTrackItem? {
        val videoId = vr.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(vr.optJSONObject("title")).ifBlank { return null }
        val artist = readText(vr.optJSONObject("ownerText"))
            .ifBlank { readText(vr.optJSONObject("shortBylineText")) }
            .ifBlank { "YouTube Music" }
        val thumb = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
            if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null
        } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val lengthText = readText(vr.optJSONObject("lengthText"))
        return MusicTrackItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            thumbnailUrl = thumb,
            durationText = lengthText
        )
    }

    private fun parseLockupViewModel(lockup: JSONObject): MusicTrackItem? {
        val tapCommand = lockup.optJSONObject("rendererContext")?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
        val videoId = tapCommand?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null
        val lockupMeta = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val titleObj = lockupMeta?.optJSONObject("title")
        val title = titleObj?.optString("content")?.takeIf { it.isNotBlank() }
            ?: readText(titleObj).takeIf { it.isNotBlank() } ?: return null
        val rows = lockupMeta?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")?.optJSONArray("metadataRows")
        val artist = rows?.optJSONObject(0)?.optJSONArray("metadataParts")?.optJSONObject(0)
            ?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() } ?: "YouTube Music"
        val thumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        return MusicTrackItem(
            url = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            thumbnailUrl = thumb
        )
    }

    private fun mapStreamInfoItem(item: StreamInfoItem): MusicTrackItem = MusicTrackItem(
        url = item.url,
        title = item.name,
        artist = item.uploaderName ?: "YouTube Music",
        thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
        durationSeconds = item.duration,
        durationText = if (item.duration > 0) formatDurationSeconds(item.duration) else "",
        isLive = item.streamType == StreamType.LIVE_STREAM || item.streamType == StreamType.AUDIO_LIVE_STREAM
    )

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    private fun hasAnyStreamEntry(sd: JSONObject): Boolean {
        if (sd.optString("hlsManifestUrl").isNotBlank()) return true
        fun hasEntries(arr: JSONArray?): Boolean {
            if (arr == null) return false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (hasFormatUrlOrCipher(obj)) return true
            }
            return false
        }
        return hasEntries(sd.optJSONArray("formats")) || hasEntries(sd.optJSONArray("adaptiveFormats"))
    }

    private fun hasFormatUrlOrCipher(f: JSONObject): Boolean =
        f.optString("url").isNotBlank() || f.optString("signatureCipher").isNotBlank() || f.optString("cipher").isNotBlank()

    private fun resolveFormatUrl(videoId: String, formatObj: JSONObject): String? {
        val directUrl = formatObj.optString("url")
        if (directUrl.isNotBlank()) return deobfuscateThrottleUrl(videoId, directUrl)
        val rawCipher = formatObj.optString("signatureCipher").ifBlank { formatObj.optString("cipher") }
        if (rawCipher.isBlank()) return null

        val params = mutableMapOf<String, String>()
        rawCipher.split("&").forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                params[URLDecoder.decode(pair.substring(0, eq), "UTF-8")] =
                    URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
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
        if (!rawUrl.contains("&n=") && !rawUrl.contains("?n=")) return rawUrl
        return runCatching {
            YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, rawUrl)
        }.getOrDefault(rawUrl)
    }

    fun normalizeMusicUrl(url: String): String {
        val id = extractVideoId(url)
        return if (id != null) "https://www.youtube.com/watch?v=$id" else url
    }

    fun isPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        if (lower.contains("/playlist?") && extractPlaylistId(url) != null) return true
        return extractPlaylistId(url) != null && extractVideoId(url) == null
    }

    fun normalizePlaylistUrl(urlOrId: String): String {
        val pid = extractPlaylistId(urlOrId) ?: urlOrId.trim().removePrefix("VL")
        return "https://www.youtube.com/playlist?list=$pid"
    }

    fun extractPlaylistId(url: String): String? {
        Regex("""[?&]list=([A-Za-z0-9_-]+)""").find(url)?.groupValues?.get(1)?.let { return it }
        return null
    }

    fun extractVideoId(url: String): String? {
        Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
        Regex("""(?:youtu\.be|shorts|live|embed)/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
        return null
    }

    private fun isAv1Codec(codec: String?): Boolean {
        val c = codec?.lowercase().orEmpty()
        return c.startsWith("av01") || c.contains("av1")
    }

    private fun formatDurationSeconds(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun userAgentForClient(sourceClient: String): String = when (sourceClient) {
        "VISIONOS" -> VISIONOS_USER_AGENT
        "ANDROID" -> ANDROID_USER_AGENT
        "ANDROID_VR" -> ANDROID_VR_USER_AGENT
        "IOS" -> IOS_USER_AGENT
        "TV_AUTH" -> SmartTubeAuthManager.TV_USER_AGENT
        else -> DownloaderImpl.USER_AGENT
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val KEY_HISTORY = "music_history_v1"
        private const val MAX_HISTORY = 80
        private const val VISIONOS_USER_AGENT =
            "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; TH)"
        private const val IOS_USER_AGENT =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_1 like Mac OS X)"
        private const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.71.26 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_USER_AGENT =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val SAFARI_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Safari/605.1.15"
    }
}
