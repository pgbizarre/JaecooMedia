package com.jaecoo.media.remote

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.jaecoo.media.BuildConfig
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.data.AppUpdater
import com.jaecoo.media.data.InstallEventBus
import com.jaecoo.media.data.InstallSessionEvent
import com.jaecoo.media.data.M3uRepository
import com.jaecoo.media.data.OfflineVideoItem
import com.jaecoo.media.data.OfflineVideoManager
import com.jaecoo.media.data.RadioRepository
import com.jaecoo.media.data.ServiceCenterManager
import com.jaecoo.media.data.ServiceCleanMode
import com.jaecoo.media.data.SmartTubeAuthManager
import com.jaecoo.media.data.UpdateInfo
import com.jaecoo.media.data.YouTubeFeedTab
import com.jaecoo.media.data.YouTubePagedResult
import com.jaecoo.media.data.YouTubeRepository
import com.jaecoo.media.data.YouTubeVideoItem
import com.jaecoo.media.data.youTubeSubCategoriesForTab
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.dhizuku.DhizukuStatus
import com.jaecoo.media.player.PlayerManager
import com.jaecoo.media.player.PopupPlayerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

data class WebRemoteStatus(
    val isRunning: Boolean = false,
    val port: Int = WebRemoteServer.DEFAULT_PORT,
    val urls: List<String> = emptyList(),
    val errorMessage: String? = null
)

class WebRemoteServer(
    private val context: Context,
    private val playerManager: PlayerManager,
    private val m3uRepository: M3uRepository,
    private val radioRepository: RadioRepository,
    private val youTubeRepository: YouTubeRepository,
    private val offlineVideoManager: OfflineVideoManager,
    private val authManager: SmartTubeAuthManager,
    private val serviceCenterManager: ServiceCenterManager,
    private val appUpdater: AppUpdater,
    private val dhizukuAppManager: DhizukuAppManager
) {
    private data class RemoteOtaState(
        val urlInput: String = "",
        val isChecking: Boolean = false,
        val isDownloading: Boolean = false,
        val downloadProgress: Int = 0,
        val updateInfo: UpdateInfo? = null,
        val downloadedApk: File? = null,
        val statusMessage: String? = null,
        val errorMessage: String? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private val ytPrefs = context.getSharedPreferences("youtube_prefs", Context.MODE_PRIVATE)
    private val otaStateFlow = MutableStateFlow(RemoteOtaState(urlInput = appUpdater.getSavedUpdateUrl()))

    init {
        scope.launch {
            InstallEventBus.events.collect { ev ->
                when (ev) {
                    InstallSessionEvent.Success -> {
                        otaStateFlow.value = otaStateFlow.value.copy(
                            errorMessage = null,
                            statusMessage = "อัปเดต JaecooMedia สำเร็จ!"
                        )
                    }
                    is InstallSessionEvent.Failure -> {
                        otaStateFlow.value = otaStateFlow.value.copy(
                            errorMessage = ev.message,
                            statusMessage = null
                        )
                    }
                    is InstallSessionEvent.NeedUserConfirm -> Unit
                }
            }
        }
    }

    private val _status = MutableStateFlow(WebRemoteStatus())
    val status: StateFlow<WebRemoteStatus> = _status.asStateFlow()

    private val cachedHtmlBytes: ByteArray by lazy {
        context.assets.open("web_remote.html").use { it.readBytes() }
    }

    fun start(port: Int = DEFAULT_PORT) {
        if (serverJob?.isActive == true) {
            refreshAddresses(port)
            return
        }
        serverJob = scope.launch {
            runCatching {
                val socket = ServerSocket(port).apply { reuseAddress = true }
                serverSocket = socket
                refreshAddresses(port, running = true)

                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch {
                        handleClient(client)
                    }
                }
            }.onFailure { err ->
                _status.value = WebRemoteStatus(
                    isRunning = false,
                    port = port,
                    errorMessage = "เปิด Web Remote ไม่สำเร็จ: ${err.message}"
                )
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _status.value = WebRemoteStatus(isRunning = false, port = DEFAULT_PORT, urls = emptyList())
    }

    fun refreshAddresses(port: Int = DEFAULT_PORT, running: Boolean = serverSocket?.isClosed == false) {
        val ips = QrCodeHelper.getLocalIpAddresses()
        val urls = ips.map { "http://$it:$port" }
        _status.value = WebRemoteStatus(
            isRunning = running,
            port = port,
            urls = urls,
            errorMessage = null
        )
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 180_000
            val input = sock.getInputStream()
            val output = sock.getOutputStream()
            val req = readHttpRequest(input, output) ?: return

            if (req.method == "OPTIONS") {
                writeResponse(sock, 204, "text/plain", ByteArray(0))
                return
            }

            try {
                when {
                    req.method == "GET" && (req.path == "/" || req.path == "/index.html") -> {
                        writeResponse(sock, 200, "text/html; charset=utf-8", cachedHtmlBytes)
                    }
                    req.method == "GET" && req.path == "/api/state" -> {
                        withContext(Dispatchers.Main) {
                            playerManager.refreshSystemVolumeState()
                        }
                        val json = buildStateJson()
                        writeJson(sock, 200, json)
                    }
                    req.method == "GET" && req.path == "/api/m3u/channels" -> {
                        val profileId = req.queryParams["profileId"].orEmpty()
                        val category = req.queryParams["category"].orEmpty()
                        val query = req.queryParams["q"].orEmpty().trim().lowercase()
                        val json = buildM3uChannelsJson(profileId, category, query)
                        writeJson(sock, 200, json)
                    }
                    req.method == "POST" && req.path == "/api/m3u/play" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val url = body.optString("url")
                        val profileId = body.optString("profileId")
                        val channel = findM3uChannel(profileId, url)
                        if (channel != null) {
                            withContext(Dispatchers.Main) {
                                playerManager.playM3u(channel)
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        } else {
                            writeJson(sock, 404, JSONObject().put("ok", false).put("error", "ไม่พบช่องที่เลือก"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/m3u/favorite" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val profileId = body.optString("profileId")
                        val url = body.optString("url")
                        val channel = findM3uChannel(profileId, url)
                        if (channel != null) {
                            m3uRepository.toggleFavorite(channel)
                            writeJson(sock, 200, JSONObject().put("ok", true).put("isFavorite", !channel.isFavorite))
                        } else {
                            writeJson(sock, 404, JSONObject().put("ok", false).put("error", "ไม่พบช่อง"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/add" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val name = body.optString("name")
                        val url = body.optString("url")
                        if (url.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "กรุณาใส่ลิงก์ M3U"))
                        } else {
                            m3uRepository.addUrlProfile(name, url)
                                .onSuccess { p ->
                                    writeJson(
                                        sock,
                                        200,
                                        JSONObject()
                                            .put("ok", true)
                                            .put("profile", profileToJson(p))
                                    )
                                }
                                .onFailure { err ->
                                    writeJson(
                                        sock,
                                        200,
                                        JSONObject().put("ok", false).put("error", err.message ?: "เพิ่มโปรไฟล์ไม่สำเร็จ")
                                    )
                                }
                        }
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/importText" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val name = body.optString("name")
                        val content = body.optString("content")
                        if (content.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไฟล์ M3U ว่างเปล่า"))
                        } else {
                            m3uRepository.addTextProfile(name, content)
                                .onSuccess { p ->
                                    writeJson(
                                        sock,
                                        200,
                                        JSONObject()
                                            .put("ok", true)
                                            .put("profile", profileToJson(p))
                                    )
                                }
                                .onFailure { err ->
                                    writeJson(
                                        sock,
                                        200,
                                        JSONObject().put("ok", false).put("error", err.message ?: "นำเข้าไฟล์ไม่สำเร็จ")
                                    )
                                }
                        }
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/update" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val profileId = body.optString("profileId")
                        val name = body.optString("name")
                        val location = body.optString("location")
                        m3uRepository.updateProfile(profileId, name, location)
                            .onSuccess { p ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", true).put("profile", profileToJson(p))
                                )
                            }
                            .onFailure { err ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", false).put("error", err.message ?: "แก้ไขโปรไฟล์ไม่สำเร็จ")
                                )
                            }
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/refresh" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val profileId = body.optString("profileId")
                        m3uRepository.refreshProfile(profileId)
                            .onSuccess { p ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", true).put("profile", profileToJson(p))
                                )
                            }
                            .onFailure { err ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", false).put("error", err.message ?: "รีเฟรชโปรไฟล์ไม่สำเร็จ")
                                )
                            }
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/delete" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val profileId = body.optString("profileId")
                        m3uRepository.deleteProfile(profileId)
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/m3u/profile/demo" -> {
                        m3uRepository.addDemoProfile()
                            .onSuccess { p ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", true).put("profile", profileToJson(p))
                                )
                            }
                            .onFailure { err ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", false).put("error", err.message ?: "โหลดโปรไฟล์ทดสอบไม่สำเร็จ")
                                )
                            }
                    }
                    req.method == "GET" && req.path == "/api/radio/stations" -> {
                        val category = req.queryParams["category"].orEmpty()
                        val query = req.queryParams["q"].orEmpty().trim().lowercase()
                        writeJson(sock, 200, buildRadioStationsJson(category, query))
                    }
                    req.method == "POST" && req.path == "/api/radio/play" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val stationId = body.optString("stationId")
                        val stationUrl = body.optString("url")
                        val target = radioRepository.stations.value.firstOrNull {
                            (stationId.isNotBlank() && it.id == stationId) ||
                                (stationUrl.isNotBlank() && it.streamUrl == stationUrl)
                        }
                        if (target == null) {
                            writeJson(sock, 404, JSONObject().put("ok", false).put("error", "ไม่พบสถานีวิทยุ"))
                        } else {
                            withContext(Dispatchers.Main) {
                                playerManager.playRadio(target)
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/radio/favorite" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val stationId = body.optString("stationId")
                        if (stationId.isNotBlank()) {
                            radioRepository.toggleFavorite(stationId)
                        }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/radio/refresh" -> {
                        radioRepository.refreshFromOnline()
                            .onSuccess { count ->
                                writeJson(sock, 200, JSONObject().put("ok", true).put("count", count))
                            }
                            .onFailure { err ->
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject().put("ok", false).put("error", err.message ?: "อัปเดตสถานีไม่สำเร็จ")
                                )
                            }
                    }
                    req.method == "GET" && req.path == "/api/yt/feed" -> {
                        val tabName = req.queryParams["tab"] ?: "HOME"
                        val subId = req.queryParams["sub"].orEmpty()
                        val tab = YouTubeFeedTab.entries.firstOrNull { it.name == tabName } ?: YouTubeFeedTab.HOME
                        when (tab) {
                            YouTubeFeedTab.CHANNELS -> {
                                val res = youTubeRepository.loadSubscribedChannels()
                                res.onSuccess { channels ->
                                    val items = channels.map { ch ->
                                        YouTubeVideoItem(
                                            url = ch.channelId,
                                            title = ch.title,
                                            channelName = ch.subscriberText.ifBlank { "ช่องที่ติดตาม" },
                                            thumbnailUrl = ch.thumbnailUrl
                                        )
                                    }
                                    writeJson(sock, 200, JSONObject().put("ok", true).put("isChannelList", true).put("items", videosToJson(items)))
                                }.onFailure { err ->
                                    writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดไม่สำเร็จ"))
                                }
                            }
                            YouTubeFeedTab.OFFLINE -> {
                                offlineVideoManager.refreshAll()
                                writeJson(sock, 200, buildOfflineJsonPayload())
                            }
                            YouTubeFeedTab.PLAY_NEXT -> {
                                val activeYt = playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube
                                val queue = playerManager.playNextQueue.value
                                    .filter { it.url.isNotBlank() && it.url != activeYt?.video?.url }
                                if (queue.isNotEmpty() || activeYt == null) {
                                    writeJson(
                                        sock,
                                        200,
                                        pagedResultToJson(YouTubePagedResult(items = queue))
                                            .put("isPlayNextTab", true)
                                            .put(
                                                "headerText",
                                                if (queue.isNotEmpty()) {
                                                    "คิวเล่นถัดไปตามลำดับ (${queue.size} คลิป) — เล่นจาก #1"
                                                } else {
                                                    ""
                                                }
                                            )
                                            .put(
                                                "emptyMessage",
                                                "ยังไม่มีรายการ Play Next — กดเลือกคลิปหรือกด +คิว เพื่อจัดลำดับเล่นถัดไป"
                                            )
                                    )
                                } else {
                                    val res = youTubeRepository.searchPaged(activeYt.video.title.take(40))
                                    res.onSuccess { paged ->
                                        val filtered = paged.items.filter { it.url != activeYt.video.url && it.url.isNotBlank() }
                                        playerManager.updateYouTubeRelatedVideos(activeYt.video.url, filtered)
                                        val updatedQueue = playerManager.playNextQueue.value
                                        writeJson(
                                            sock,
                                            200,
                                            pagedResultToJson(paged.copy(items = updatedQueue))
                                                .put("isPlayNextTab", true)
                                                .put("headerText", "คิวเล่นถัดไปตามลำดับ (${updatedQueue.size} คลิป) — เล่นจาก #1")
                                        )
                                    }.onFailure { err ->
                                        writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดไม่สำเร็จ"))
                                    }
                                }
                            }
                            YouTubeFeedTab.THIS_CHANNEL -> {
                                val activeYt = playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube
                                if (activeYt == null) {
                                    writeJson(
                                        sock,
                                        200,
                                        JSONObject()
                                            .put("ok", true)
                                            .put("items", JSONArray())
                                            .put("emptyMessage", "ยังไม่ได้เปิดเล่นวิดีโอ — กดเล่นคลิป YouTube ก่อนเพื่อดูคลิปอื่นของช่องนี้")
                                    )
                                } else {
                                    val res = youTubeRepository.loadChannelVideosPaged(
                                        channelId = activeYt.video.channelId,
                                        channelTitle = activeYt.video.channelName
                                    )
                                    res.onSuccess { paged ->
                                        writeJson(
                                            sock,
                                            200,
                                            pagedResultToJson(paged)
                                                .put("headerText", "วิดีโออื่นๆ ของช่อง: ${activeYt.video.channelName}")
                                        )
                                    }.onFailure { err ->
                                        writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดช่องไม่สำเร็จ"))
                                    }
                                }
                            }
                            YouTubeFeedTab.SEARCH_HISTORY -> {
                                val history = loadSearchHistory()
                                writeJson(
                                    sock,
                                    200,
                                    JSONObject()
                                        .put("ok", true)
                                        .put("isSearchHistory", true)
                                        .put("history", JSONArray(history))
                                )
                            }
                            else -> {
                                val subs = youTubeSubCategoriesForTab(tab)
                                val sub = subs.firstOrNull { it.id == subId } ?: subs.firstOrNull()
                                val res = youTubeRepository.loadFeedPaged(tab, sub)
                                res.onSuccess { paged ->
                                    writeJson(sock, 200, pagedResultToJson(paged))
                                }.onFailure { err ->
                                    writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดไม่สำเร็จ"))
                                }
                            }
                        }
                    }
                    req.method == "GET" && req.path == "/api/yt/more" -> {
                        val token = req.queryParams["token"].orEmpty()
                        val isSearch = req.queryParams["isSearch"] == "true"
                        if (token.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่มี continuation token"))
                        } else {
                            val res = youTubeRepository.loadMore(token, isSearch)
                            res.onSuccess { paged ->
                                writeJson(sock, 200, pagedResultToJson(paged))
                            }.onFailure { err ->
                                writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดหน้าถัดไปไม่สำเร็จ"))
                            }
                        }
                    }
                    req.method == "POST" && req.path == "/api/yt/history/delete" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val q = body.optString("query")
                        val updated = deleteSearchHistoryItem(q)
                        writeJson(sock, 200, JSONObject().put("ok", true).put("history", JSONArray(updated)))
                    }
                    req.method == "POST" && req.path == "/api/yt/history/clear" -> {
                        clearSearchHistory()
                        writeJson(sock, 200, JSONObject().put("ok", true).put("history", JSONArray()))
                    }
                    req.method == "GET" && req.path == "/api/yt/channel" -> {
                        val cid = req.queryParams["id"].orEmpty()
                        val title = req.queryParams["title"].orEmpty()
                        val res = youTubeRepository.loadChannelVideosPaged(cid, title)
                        res.onSuccess { paged ->
                            writeJson(
                                sock,
                                200,
                                pagedResultToJson(paged)
                                    .put("headerText", if (title.isNotBlank()) "ช่อง: $title" else "")
                            )
                        }.onFailure { err ->
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "โหลดช่องไม่สำเร็จ"))
                        }
                    }
                    req.method == "GET" && req.path == "/api/yt/search" -> {
                        val q = req.queryParams["q"].orEmpty().trim()
                        if (q.isEmpty()) {
                            writeJson(sock, 200, JSONObject().put("ok", true).put("items", JSONArray()))
                        } else {
                            recordSearchHistory(q)
                            val res = youTubeRepository.searchPaged(q)
                            res.onSuccess { paged ->
                                writeJson(sock, 200, pagedResultToJson(paged))
                            }.onFailure { err ->
                                writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "ค้นหาไม่สำเร็จ"))
                            }
                        }
                    }
                    req.method == "POST" && req.path == "/api/yt/play" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val videoUrl = body.optString("url")
                        val preferOffline = body.optBoolean("preferOffline", false)
                        if (videoUrl.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่มี URL คลิป"))
                        } else {
                            val existingOffline = offlineVideoManager.getOfflineVideoByUrl(videoUrl)
                            if (preferOffline && existingOffline != null) {
                                playOfflineItemOnPlayer(existingOffline)
                                writeJson(sock, 200, JSONObject().put("ok", true).put("isOffline", true))
                            } else {
                                val startHeight = when (playerManager.uiState.value.youtubeStartQualityMode) {
                                    com.jaecoo.media.player.YouTubeStartQualityMode.FIXED_480,
                                    com.jaecoo.media.player.YouTubeStartQualityMode.AUTO_480_TO_720 -> 480
                                    com.jaecoo.media.player.YouTubeStartQualityMode.FIXED_720 -> 720
                                }
                                val resumePos = youTubeRepository.getResumePositionMs(videoUrl)
                                val res = youTubeRepository.extractStreams(
                                    videoUrl = videoUrl,
                                    preferredStartHeight = startHeight
                                )
                                res.onSuccess { extracted ->
                                    withContext(Dispatchers.Main) {
                                        playerManager.playYouTube(
                                            video = extracted.video,
                                            options = extracted.options,
                                            audioTracks = extracted.audioTracks,
                                            selectedAudioIndex = extracted.selectedAudioIndex,
                                            relatedVideos = extracted.relatedVideos,
                                            preferredHeight = 720,
                                            initialSeekPositionMs = if (extracted.video.isLive) 0L else resumePos,
                                            tracking = extracted.tracking,
                                            sourceClient = extracted.sourceClient
                                        )
                                    }
                                    if (extracted.relatedVideos.isEmpty()) {
                                        scope.launch {
                                            val fetched = youTubeRepository.loadRelatedVideos(extracted.video.url)
                                            if (fetched.isNotEmpty()) {
                                                withContext(Dispatchers.Main) {
                                                    playerManager.updateYouTubeRelatedVideos(extracted.video.url, fetched)
                                                }
                                            }
                                        }
                                    }
                                    writeJson(sock, 200, JSONObject().put("ok", true))
                                }.onFailure { err ->
                                    if (existingOffline != null) {
                                        playOfflineItemOnPlayer(existingOffline)
                                        writeJson(sock, 200, JSONObject().put("ok", true).put("isOffline", true))
                                    } else {
                                        writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "เล่นคลิปไม่สำเร็จ"))
                                    }
                                }
                            }
                        }
                    }
                    req.method == "POST" && req.path == "/api/yt/queue/add" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val video = videoItemFromJson(body)
                        if (video.url.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่มี URL คลิป"))
                        } else {
                            val pos = withContext(Dispatchers.Main) {
                                playerManager.addToPlayNextQueue(video)
                            }
                            val queue = playerManager.playNextQueue.value
                            writeJson(
                                sock,
                                200,
                                JSONObject()
                                    .put("ok", pos != 0)
                                    .put("position", pos)
                                    .put("count", queue.size)
                                    .put("message", if (pos == 0) "คลิปนี้กำลังเล่นอยู่แล้ว" else "เพิ่มเข้าคิวเล่นต่อ (#$pos) แล้ว")
                                    .put("items", videosToJson(queue))
                            )
                        }
                    }
                    req.method == "POST" && req.path == "/api/yt/queue/move" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val index = body.optInt("index", -1)
                        val delta = body.optInt("delta", 0)
                        val toFirst = body.optBoolean("toFirst", false)
                        val updated = withContext(Dispatchers.Main) {
                            if (toFirst) {
                                playerManager.movePlayNextToFirst(index)
                            } else {
                                playerManager.movePlayNextItem(index, delta)
                            }
                        }
                        writeJson(
                            sock,
                            200,
                            pagedResultToJson(YouTubePagedResult(items = updated))
                                .put("isPlayNextTab", true)
                                .put("headerText", "คิวเล่นถัดไปตามลำดับ (${updated.size} คลิป) — เล่นจาก #1")
                        )
                    }
                    req.method == "POST" && req.path == "/api/yt/queue/remove" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val index = body.optInt("index", -1)
                        val url = body.optString("url")
                        val updated = withContext(Dispatchers.Main) {
                            playerManager.removeFromPlayNextQueue(index, url)
                        }
                        writeJson(
                            sock,
                            200,
                            pagedResultToJson(YouTubePagedResult(items = updated))
                                .put("isPlayNextTab", true)
                                .put(
                                    "headerText",
                                    if (updated.isNotEmpty()) {
                                        "คิวเล่นถัดไปตามลำดับ (${updated.size} คลิป) — เล่นจาก #1"
                                    } else {
                                        ""
                                    }
                                )
                                .put(
                                    "emptyMessage",
                                    "ยังไม่มีรายการ Play Next — กดเลือกคลิปหรือกด +คิว เพื่อจัดลำดับเล่นถัดไป"
                                )
                        )
                    }
                    req.method == "POST" && req.path == "/api/yt/queue/clear" -> {
                        withContext(Dispatchers.Main) {
                            playerManager.clearPlayNextQueue(keepAutoRelated = false)
                        }
                        writeJson(
                            sock,
                            200,
                            pagedResultToJson(YouTubePagedResult(items = emptyList()))
                                .put("isPlayNextTab", true)
                                .put("headerText", "")
                                .put("emptyMessage", "ยังไม่มีรายการ Play Next — กดเลือกคลิปหรือกด +คิว เพื่อจัดลำดับเล่นถัดไป")
                        )
                    }
                    req.method == "GET" && req.path == "/api/yt/offline/status" -> {
                        offlineVideoManager.refreshAll()
                        writeJson(sock, 200, buildOfflineJsonPayload())
                    }
                    req.method == "POST" && req.path == "/api/yt/offline/download" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val useActive = body.optBoolean("useActive", false)
                        val activeYt = playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube
                        val video = if (useActive || body.optString("url").isBlank()) {
                            activeYt?.video
                        } else {
                            videoItemFromJson(body)
                        }
                        if (video == null || video.url.isBlank()) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่พบข้อมูลคลิปสำหรับดาวน์โหลด"))
                        } else if (video.isLive) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ไม่สามารถดาวน์โหลดสตรีมไลฟ์สดได้"))
                        } else {
                            offlineVideoManager.startDownload(video)
                            writeJson(
                                sock,
                                200,
                                buildOfflineJsonPayload()
                                    .put("message", "เริ่มดาวน์โหลด Offline: ${video.title}")
                            )
                        }
                    }
                    req.method == "POST" && req.path == "/api/yt/offline/cancel" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val videoId = body.optString("videoId")
                        if (videoId.isNotBlank()) {
                            offlineVideoManager.cancelDownload(videoId)
                        }
                        writeJson(sock, 200, buildOfflineJsonPayload())
                    }
                    req.method == "POST" && req.path == "/api/yt/offline/delete" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val videoId = body.optString("videoId")
                        if (videoId.isNotBlank()) {
                            offlineVideoManager.deleteOfflineVideoNow(videoId)
                        }
                        writeJson(sock, 200, buildOfflineJsonPayload())
                    }
                    req.method == "POST" && req.path == "/api/yt/offline/clear" -> {
                        offlineVideoManager.deleteAllOfflineVideosNow()
                        writeJson(sock, 200, buildOfflineJsonPayload())
                    }
                    req.method == "POST" && req.path == "/api/player/toggle" -> {
                        withContext(Dispatchers.Main) { playerManager.togglePlayPause() }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/player/prev" -> {
                        if (playerManager.uiState.value.activeMedia is ActiveMedia.YouTube) {
                            withContext(Dispatchers.Main) { playerManager.skipYouTubePrevious() }
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        } else {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ย้อนคลิปได้เฉพาะโหมด YouTube"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/player/next" -> {
                        if (playerManager.uiState.value.activeMedia is ActiveMedia.YouTube) {
                            withContext(Dispatchers.Main) { playerManager.skipYouTubeNext() }
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        } else {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ข้ามคลิปได้เฉพาะโหมด YouTube"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/player/seek" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val deltaMs = body.optLong("deltaMs", 0L)
                        withContext(Dispatchers.Main) { playerManager.seekRelative(deltaMs) }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/player/speed" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val speed = body.optDouble("speed", 1.0).toFloat()
                        withContext(Dispatchers.Main) { playerManager.setPlaybackSpeed(speed) }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/player/quality" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val index = body.optInt("index", 0)
                        withContext(Dispatchers.Main) { playerManager.selectYouTubeQuality(index) }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/player/audioTrack" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val index = body.optInt("index", 0)
                        withContext(Dispatchers.Main) { playerManager.selectYouTubeAudioTrack(index) }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/player/popup" -> {
                        val isPopupNow = playerManager.uiState.value.isPopupActive
                        if (isPopupNow) {
                            withContext(Dispatchers.Main) { PopupPlayerService.stop(context) }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("popup", false))
                        } else if (Settings.canDrawOverlays(context)) {
                            withContext(Dispatchers.Main) { PopupPlayerService.start(context) }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("popup", true))
                        } else {
                            writeJson(
                                sock,
                                200,
                                JSONObject()
                                    .put("ok", false)
                                    .put("error", "กรุณาเปิดสิทธิ์แสดงหน้าต่างลอย (Overlay) บนจอรถก่อนครับ")
                            )
                        }
                    }
                    req.method == "POST" && req.path == "/api/audio/gain" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        withContext(Dispatchers.Main) {
                            if (body.has("gainDb")) {
                                playerManager.setAudioGainDb(body.optInt("gainDb", 0))
                            } else if (body.has("deltaDb")) {
                                playerManager.stepAudioGainDb(body.optInt("deltaDb", 0))
                            }
                        }
                        writeJson(
                            sock,
                            200,
                            JSONObject()
                                .put("ok", true)
                                .put("audioGainDb", playerManager.uiState.value.audioGainDb)
                        )
                    }
                    req.method == "POST" && req.path == "/api/audio/volume" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        withContext(Dispatchers.Main) {
                            if (body.has("percent")) {
                                playerManager.setSystemVolumePercent(body.optInt("percent", 50))
                            } else if (body.has("deltaPercent")) {
                                playerManager.stepSystemVolumePercent(body.optInt("deltaPercent", 0))
                            }
                        }
                        writeJson(
                            sock,
                            200,
                            JSONObject()
                                .put("ok", true)
                                .put("systemVolumePercent", playerManager.uiState.value.systemVolumePercent)
                        )
                    }
                    req.method == "POST" && req.path == "/api/player/stop" -> {
                        withContext(Dispatchers.Main) {
                            PopupPlayerService.stop(context)
                            playerManager.stopAndClear()
                        }
                        writeJson(sock, 200, JSONObject().put("ok", true))
                    }
                    req.method == "POST" && req.path == "/api/system/wifi-settings" -> {
                        val opened = runCatching {
                            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                            true
                        }.getOrDefault(false)
                        if (opened) {
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        } else {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ไม่สามารถเปิดหน้าตั้งค่า Wi-Fi บนรถได้"))
                        }
                    }
                    req.method == "POST" && req.path == "/api/system/system-settings" -> {
                        val opened = listOf(
                            Intent().setClassName("com.android.settings", "com.android.settings.Settings\$SystemDashboardActivity"),
                            Intent("android.settings.SYSTEM_SETTINGS"),
                            Intent(Settings.ACTION_SETTINGS)
                        ).any { candidate ->
                            runCatching {
                                candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(candidate)
                                true
                            }.getOrDefault(false)
                        }
                        if (opened) {
                            writeJson(sock, 200, JSONObject().put("ok", true))
                        } else {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ไม่สามารถเปิดหน้า System Settings บนรถได้"))
                        }
                    }
                    req.method == "GET" && req.path == "/api/service/status" -> {
                        if (!serviceCenterManager.uiState.value.isBusy) {
                            serviceCenterManager.refreshSummary()
                        }
                        writeJson(sock, 200, buildServiceStatusJson())
                    }
                    req.method == "POST" && req.path == "/api/service/backup" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val selectedSet = parseSelectedPackages(body.optJSONArray("packages"))
                        if (serviceCenterManager.uiState.value.isBusy) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่ กรุณารอสักครู่"))
                        } else {
                            scope.launch {
                                serviceCenterManager.createBackupZip(
                                    selectedPackages = selectedSet,
                                    exportToDownloads = true
                                )
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "GET" && req.path == "/api/service/backup/download" -> {
                        val file = serviceCenterManager.getLatestBackupFile()
                        if (file == null || !file.exists()) {
                            writeJson(sock, 404, JSONObject().put("ok", false).put("error", "ยังไม่มีไฟล์สำรอง กรุณากดสำรองข้อมูลก่อน"))
                        } else {
                            writeFileDownloadResponse(sock, file)
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/clean" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val modeStr = body.optString("mode", "hide")
                        val autoBackup = body.optBoolean("autoBackup", true)
                        val selectedSet = parseSelectedPackages(body.optJSONArray("packages"))
                        val mode = if (modeStr == "uninstall") {
                            ServiceCleanMode.UNINSTALL_USER_APPS
                        } else {
                            ServiceCleanMode.HIDE_USER_APPS
                        }
                        if (serviceCenterManager.uiState.value.isBusy) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่ กรุณารอสักครู่"))
                        } else {
                            scope.launch {
                                serviceCenterManager.prepareForServiceCenter(
                                    mode = mode,
                                    autoBackupFirst = autoBackup,
                                    selectedPackages = selectedSet
                                )
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/factory-reset" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val autoBackup = body.optBoolean("autoBackup", true)
                        val promptSelfDelete = body.optBoolean("promptSelfDelete", true)
                        val selectedSet = parseSelectedPackages(body.optJSONArray("packages"))
                        if (serviceCenterManager.uiState.value.isBusy) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่ กรุณารอสักครู่"))
                        } else {
                            scope.launch {
                                serviceCenterManager.resetCarToFactoryStock(
                                    autoBackupFirst = autoBackup,
                                    selectedPackages = selectedSet,
                                    promptSelfDeleteOnDevice = promptSelfDelete
                                )
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/restore/hidden" -> {
                        if (serviceCenterManager.uiState.value.isBusy) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่"))
                        } else {
                            scope.launch {
                                serviceCenterManager.restoreHiddenAppsAfterService()
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/app/stop" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val pkg = body.optString("packageName").trim()
                        if (pkg.isBlank() || pkg == context.packageName) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่สามารถบังคับหยุดแพ็กเกจนี้ได้"))
                        } else {
                            val r = dhizukuAppManager.stopPackage(pkg)
                            r.onSuccess {
                                writeJson(sock, 200, JSONObject().put("ok", true))
                            }.onFailure { err ->
                                writeJson(sock, 200, JSONObject().put("ok", false).put("error", err.message ?: "บังคับหยุดแอปไม่สำเร็จ"))
                            }
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/app/uninstall" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val pkg = body.optString("packageName").trim()
                        if (pkg.isBlank() || pkg == context.packageName || !serviceCenterManager.isUserAppSafeToUninstall(pkg)) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่อนุญาตให้ถอนการติดตั้งแพ็กเกจระบบหรือแอปหลักนี้"))
                        } else {
                            val r = dhizukuAppManager.uninstallPackage(pkg, allowDhizuku = false)
                            if (r.isSuccess) {
                                serviceCenterManager.refreshSummary()
                                writeJson(sock, 200, JSONObject().put("ok", true))
                            } else {
                                writeJson(sock, 200, JSONObject().put("ok", false).put("error", r.exceptionOrNull()?.message ?: "ถอนการติดตั้งไม่สำเร็จ"))
                            }
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/restore/local" -> {
                        val latest = serviceCenterManager.getLatestBackupFile()
                        if (latest == null) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ไม่พบไฟล์สำรองในเครื่อง"))
                        } else if (serviceCenterManager.uiState.value.isBusy) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่"))
                        } else {
                            scope.launch {
                                serviceCenterManager.restoreFromBackupZip(latest)
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/service/restore/upload" -> {
                        val uploaded = req.uploadedFile
                        val uploadErr = req.uploadError
                        if (uploadErr != null) {
                            runCatching { uploaded?.delete() }
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", uploadErr))
                        } else if (uploaded == null || !uploaded.exists() || uploaded.length() == 0L) {
                            writeJson(sock, 400, JSONObject().put("ok", false).put("error", "ไม่พบไฟล์ .zip ที่อัปโหลด"))
                        } else if (serviceCenterManager.uiState.value.isBusy) {
                            runCatching { uploaded.delete() }
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังทำงานค้างอยู่"))
                        } else {
                            scope.launch {
                                try {
                                    serviceCenterManager.restoreFromBackupZip(uploaded)
                                } finally {
                                    runCatching { uploaded.delete() }
                                }
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "GET" && req.path == "/api/ota/status" -> {
                        dhizukuAppManager.refreshStatus()
                        writeJson(sock, 200, buildOtaStatusJson())
                    }
                    req.method == "POST" && req.path == "/api/ota/check" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val reqUrl = body.optString("url").trim()
                            .ifBlank { otaStateFlow.value.urlInput.ifBlank { appUpdater.getSavedUpdateUrl() } }
                        val cur = otaStateFlow.value
                        if (cur.isChecking || cur.isDownloading) {
                            writeJson(sock, 200, buildOtaStatusJson())
                        } else {
                            otaStateFlow.value = cur.copy(
                                urlInput = reqUrl,
                                isChecking = true,
                                errorMessage = null,
                                statusMessage = "กำลังตรวจสอบเวอร์ชันล่าสุด...",
                                updateInfo = null,
                                downloadedApk = null
                            )
                            appUpdater.checkForUpdate(reqUrl)
                                .onSuccess { info ->
                                    otaStateFlow.value = otaStateFlow.value.copy(
                                        isChecking = false,
                                        updateInfo = info,
                                        errorMessage = null,
                                        statusMessage = if (info.isNewer) {
                                            "พบเวอร์ชันพร้อมติดตั้ง: ${info.versionName}"
                                        } else {
                                            "คุณใช้งานเวอร์ชันล่าสุดแล้ว (${info.versionName})"
                                        }
                                    )
                                }
                                .onFailure { err ->
                                    otaStateFlow.value = otaStateFlow.value.copy(
                                        isChecking = false,
                                        errorMessage = err.message ?: "ตรวจสอบอัปเดตไม่สำเร็จ",
                                        statusMessage = null
                                    )
                                }
                            writeJson(sock, 200, buildOtaStatusJson())
                        }
                    }
                    req.method == "POST" && req.path == "/api/ota/install" -> {
                        val body = JSONObject(req.body.ifBlank { "{}" })
                        val cur = otaStateFlow.value
                        val targetApkUrl = body.optString("apkUrl").trim()
                            .ifBlank { cur.updateInfo?.apkUrl.orEmpty() }
                        if (cur.isDownloading) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กำลังดาวน์โหลดอัปเดตอยู่"))
                        } else if (targetApkUrl.isBlank()) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "กรุณากดตรวจสอบอัปเดตก่อน"))
                        } else {
                            otaStateFlow.value = cur.copy(
                                isDownloading = true,
                                downloadProgress = 0,
                                errorMessage = null,
                                statusMessage = "กำลังดาวน์โหลดไฟล์อัปเดต..."
                            )
                            scope.launch {
                                appUpdater.downloadApk(targetApkUrl) { pct ->
                                    otaStateFlow.value = otaStateFlow.value.copy(downloadProgress = pct)
                                }.onSuccess { apkFile ->
                                    otaStateFlow.value = otaStateFlow.value.copy(
                                        isDownloading = false,
                                        downloadProgress = 100,
                                        downloadedApk = apkFile,
                                        statusMessage = "ดาวน์โหลดเสร็จแล้ว กำลังติดตั้ง..."
                                    )
                                    installOtaApk(apkFile)
                                }.onFailure { err ->
                                    otaStateFlow.value = otaStateFlow.value.copy(
                                        isDownloading = false,
                                        errorMessage = err.message ?: "ดาวน์โหลด APK ไม่สำเร็จ",
                                        statusMessage = null
                                    )
                                }
                            }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/ota/reinstall" -> {
                        val apkFile = otaStateFlow.value.downloadedApk
                        if (apkFile == null || !apkFile.exists()) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ยังไม่มีไฟล์ APK ที่โหลดไว้"))
                        } else {
                            scope.launch { installOtaApk(apkFile) }
                            writeJson(sock, 200, JSONObject().put("ok", true).put("started", true))
                        }
                    }
                    req.method == "POST" && req.path == "/api/ota/saveDownloads" -> {
                        val st = otaStateFlow.value
                        val apkFile = st.downloadedApk
                        if (apkFile == null || !apkFile.exists()) {
                            writeJson(sock, 200, JSONObject().put("ok", false).put("error", "ยังไม่มีไฟล์ APK ที่โหลดไว้"))
                        } else {
                            val ver = st.updateInfo?.versionName ?: "latest"
                            appUpdater.saveToDownloads(apkFile, "JaecooMedia-$ver.apk")
                                .onSuccess { msg ->
                                    otaStateFlow.value = otaStateFlow.value.copy(statusMessage = msg, errorMessage = null)
                                }
                                .onFailure { err ->
                                    otaStateFlow.value = otaStateFlow.value.copy(
                                        errorMessage = err.message ?: "บันทึกไฟล์ลง Download ไม่สำเร็จ"
                                    )
                                }
                            writeJson(sock, 200, buildOtaStatusJson())
                        }
                    }
                    req.method == "POST" && req.path == "/api/ota/refreshHome" -> {
                        dhizukuAppManager.refreshHomeLauncher()
                            .onSuccess { msg ->
                                otaStateFlow.value = otaStateFlow.value.copy(statusMessage = msg, errorMessage = null)
                            }
                            .onFailure { err ->
                                otaStateFlow.value = otaStateFlow.value.copy(
                                    errorMessage = err.message ?: "รีเฟรชหน้า Home ไม่สำเร็จ"
                                )
                            }
                        writeJson(sock, 200, buildOtaStatusJson())
                    }
                    req.method == "POST" && req.path == "/api/ota/reboot" -> {
                        dhizukuAppManager.rebootDeviceAsOwner()
                            .onSuccess { msg ->
                                otaStateFlow.value = otaStateFlow.value.copy(statusMessage = msg, errorMessage = null)
                            }
                            .onFailure { err ->
                                otaStateFlow.value = otaStateFlow.value.copy(
                                    errorMessage = err.message ?: "รีสตาร์ทจอรถไม่สำเร็จ"
                                )
                            }
                        writeJson(sock, 200, buildOtaStatusJson())
                    }
                    else -> {
                        writeJson(sock, 404, JSONObject().put("ok", false).put("error", "Not found"))
                    }
                }
            } catch (t: Throwable) {
                writeJson(sock, 500, JSONObject().put("ok", false).put("error", t.message ?: "Server error"))
            }
        }
    }

    private fun buildStateJson(): JSONObject {
        val ps = playerManager.uiState.value
        val activeObj = JSONObject()
        when (val active = ps.activeMedia) {
            null -> activeObj.put("type", "none")
            is ActiveMedia.M3u -> {
                activeObj.put("type", "m3u")
                activeObj.put("title", active.title)
                activeObj.put("subtitle", active.subtitle)
                activeObj.put("url", active.channel.url)
            }
            is ActiveMedia.Radio -> {
                activeObj.put("type", "radio")
                activeObj.put("title", active.title)
                activeObj.put("subtitle", active.subtitle)
                activeObj.put("url", active.station.streamUrl)
            }
            is ActiveMedia.YouTube -> {
                val vidKey = offlineVideoManager.resolveVideoKey(active.video.url)
                val isOfflineSaved = offlineVideoManager.getOfflineVideoByUrl(active.video.url) != null
                activeObj.put("type", "youtube")
                activeObj.put("title", active.title)
                activeObj.put("subtitle", active.subtitle)
                activeObj.put("url", active.video.url)
                activeObj.put("videoId", vidKey)
                activeObj.put("channelName", active.video.channelName)
                activeObj.put("thumbnailUrl", active.video.thumbnailUrl ?: "")
                activeObj.put("durationText", active.video.durationText)
                activeObj.put("isLive", active.video.isLive)
                activeObj.put("isOffline", active.isOffline)
                activeObj.put("isOfflineSaved", isOfflineSaved)
                activeObj.put("selectedQualityIndex", active.selectedIndex)
                val qArr = JSONArray()
                active.options.forEachIndexed { idx, opt ->
                    qArr.put(JSONObject().put("index", idx).put("label", opt.label))
                }
                activeObj.put("qualities", qArr)
                activeObj.put("selectedAudioIndex", active.selectedAudioIndex)
                val aArr = JSONArray()
                active.audioTracks.forEachIndexed { idx, tr ->
                    aArr.put(JSONObject().put("index", idx).put("label", tr.label))
                }
                activeObj.put("audioTracks", aArr)
            }
        }

        val profilesArr = JSONArray()
        m3uRepository.profiles.value.forEach { p ->
            profilesArr.put(profileToJson(p))
        }

        val ytTabsArr = JSONArray()
        YouTubeFeedTab.entries.forEach { tab ->
            val subsArr = JSONArray()
            youTubeSubCategoriesForTab(tab).forEach { sub ->
                subsArr.put(JSONObject().put("id", sub.id).put("label", sub.label))
            }
            val label = if (tab == YouTubeFeedTab.OFFLINE) {
                val cnt = offlineVideoManager.offlineVideos.value.size
                if (cnt > 0) "Offline VDO ($cnt)" else "Offline VDO"
            } else {
                tab.label
            }
            ytTabsArr.put(
                JSONObject()
                    .put("id", tab.name)
                    .put("label", label)
                    .put("requiresAuth", tab.requiresAuth)
                    .put("subCategories", subsArr)
            )
        }

        val queue = playerManager.playNextQueue.value
        val activeDlArr = JSONArray()
        offlineVideoManager.activeDownloads.value.values.forEach { dl ->
            activeDlArr.put(
                JSONObject()
                    .put("videoId", dl.videoId)
                    .put("url", dl.url)
                    .put("title", dl.title)
                    .put("progressPercent", dl.progressPercent)
                    .put("stageLabel", dl.stageLabel)
            )
        }

        val acc = authManager.accountState.value
        return JSONObject()
            .put("isPlaying", ps.isPlaying)
            .put("isBuffering", ps.isBuffering)
            .put("isPopupActive", ps.isPopupActive)
            .put("playbackSpeed", ps.playbackSpeed.toDouble())
            .put("audioGainDb", ps.audioGainDb)
            .put("systemVolumePercent", ps.systemVolumePercent)
            .put("isSystemVolumeFixed", ps.isSystemVolumeFixed)
            .put("autoSystemVolumeEnabled", ps.autoSystemVolumeEnabled)
            .put("targetSystemVolumePercent", ps.targetSystemVolumePercent)
            .put("errorMessage", ps.errorMessage ?: JSONObject.NULL)
            .put("activeMedia", activeObj)
            .put("profiles", profilesArr)
            .put("ytTabs", ytTabsArr)
            .put("playNextCount", queue.size)
            .put("playNextKey", queue.joinToString("|") { it.url })
            .put("offlineCount", offlineVideoManager.offlineVideos.value.size)
            .put("activeDownloads", activeDlArr)
            .put("isGoogleLoggedIn", acc.isLoggedIn)
            .put("googleName", acc.accountName ?: "")
    }

    private fun profileToJson(p: com.jaecoo.media.data.M3uProfile): JSONObject {
        return JSONObject()
            .put("id", p.id)
            .put("name", p.name)
            .put("location", p.location)
            .put("isLocalFile", p.isLocalFile)
            .put("channelCount", p.channels.size)
            .put("updatedAt", p.updatedAt)
    }

    private fun buildRadioStationsJson(category: String, query: String): JSONObject {
        val all = radioRepository.stations.value
        val categories = buildList {
            add("ทั้งหมด")
            add("★ ช่องโปรด")
            addAll(all.map { it.category }.filter { it.isNotBlank() }.distinct())
        }
        val activeCategory = if (category.isNotBlank() && categories.contains(category)) category else "ทั้งหมด"
        val filtered = all.filter { st ->
            when (activeCategory) {
                "ทั้งหมด" -> true
                "★ ช่องโปรด" -> st.isFavorite
                else -> st.category == activeCategory
            }
        }.filter { st ->
            query.isEmpty() ||
                st.name.lowercase().contains(query) ||
                st.tags.lowercase().contains(query) ||
                st.state.lowercase().contains(query) ||
                st.category.lowercase().contains(query)
        }.sortedByDescending { it.isFavorite }

        val catArr = JSONArray()
        categories.forEach { catArr.put(it) }

        val arr = JSONArray()
        filtered.forEach { st ->
            arr.put(
                JSONObject()
                    .put("id", st.id)
                    .put("name", st.name)
                    .put("streamUrl", st.streamUrl)
                    .put("category", st.category)
                    .put("state", st.state)
                    .put("logoUrl", st.logoUrl ?: "")
                    .put("codec", st.codec)
                    .put("bitrate", st.bitrate)
                    .put("isFavorite", st.isFavorite)
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("categories", catArr)
            .put("activeCategory", activeCategory)
            .put("stations", arr)
    }

    private fun buildM3uChannelsJson(profileId: String, category: String, query: String): JSONObject {
        val profiles = m3uRepository.profiles.value
        val targetProfile = if (profileId.isNotBlank()) {
            profiles.firstOrNull { it.id == profileId }
        } else {
            profiles.firstOrNull()
        }

        val allChannels = targetProfile?.channels.orEmpty()
        val categories = buildList {
            add("ทั้งหมด")
            if (allChannels.any { it.isFavorite }) {
                add("★ ช่องโปรด")
            }
            addAll(allChannels.map { it.group }.distinct().sorted())
        }

        val activeCategory = if (category.isNotBlank() && categories.contains(category)) category else "ทั้งหมด"

        val channels = allChannels
            .filter { ch ->
                when (activeCategory) {
                    "ทั้งหมด" -> true
                    "★ ช่องโปรด" -> ch.isFavorite
                    else -> ch.group == activeCategory
                }
            }
            .filter { ch ->
                query.isEmpty() ||
                    ch.name.lowercase().contains(query) ||
                    ch.group.lowercase().contains(query)
            }
            .sortedByDescending { it.isFavorite }

        val catArr = JSONArray()
        categories.forEach { catArr.put(it) }

        val arr = JSONArray()
        channels.forEach { ch ->
            arr.put(
                JSONObject()
                    .put("id", ch.id)
                    .put("name", ch.name)
                    .put("url", ch.url)
                    .put("group", ch.group)
                    .put("logoUrl", ch.logoUrl ?: "")
                    .put("isFavorite", ch.isFavorite)
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("profileId", targetProfile?.id ?: "")
            .put("profileName", targetProfile?.name ?: "")
            .put("isLocalFile", targetProfile?.isLocalFile ?: false)
            .put("categories", catArr)
            .put("activeCategory", activeCategory)
            .put("channels", arr)
    }

    private fun findM3uChannel(profileId: String, url: String) =
        m3uRepository.profiles.value
            .let { list ->
                if (profileId.isNotBlank()) list.filter { it.id == profileId } else list
            }
            .flatMap { it.channels }
            .firstOrNull { it.url == url }

    private fun loadSearchHistory(): List<String> {
        val raw = ytPrefs.getString("search_history_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSearchHistory(items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        ytPrefs.edit().putString("search_history_json", arr.toString()).apply()
    }

    private fun recordSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val updated = buildList {
            add(trimmed)
            loadSearchHistory()
                .filterNot { it.equals(trimmed, ignoreCase = true) }
                .take(49)
                .forEach { add(it) }
        }
        saveSearchHistory(updated)
    }

    private fun deleteSearchHistoryItem(query: String): List<String> {
        val updated = loadSearchHistory().filterNot { it == query }
        saveSearchHistory(updated)
        return updated
    }

    private fun clearSearchHistory() {
        saveSearchHistory(emptyList())
    }

    private fun pagedResultToJson(paged: YouTubePagedResult): JSONObject {
        return JSONObject()
            .put("ok", true)
            .put("items", videosToJson(paged.items))
            .put("continuationToken", paged.continuationToken ?: "")
            .put("continuationIsSearch", paged.continuationIsSearch)
    }

    private fun videosToJson(items: List<YouTubeVideoItem>): JSONArray {
        val offlineSavedIds = offlineVideoManager.offlineVideos.value.map { it.videoId }.toSet()
        val activeDownloads = offlineVideoManager.activeDownloads.value
        val arr = JSONArray()
        items.forEach { v ->
            val vidKey = offlineVideoManager.resolveVideoKey(v.url)
            val dl = activeDownloads[vidKey]
            arr.put(
                JSONObject()
                    .put("videoId", vidKey)
                    .put("url", v.url)
                    .put("title", v.title)
                    .put("channelName", v.channelName)
                    .put("channelId", v.channelId)
                    .put("thumbnailUrl", v.thumbnailUrl ?: "")
                    .put("durationText", v.durationText)
                    .put("subtitleMeta", v.subtitleMeta)
                    .put("isLive", v.isLive)
                    .put("isOfflineSaved", offlineSavedIds.contains(vidKey))
                    .put("isDownloading", dl != null)
                    .put("downloadPercent", dl?.progressPercent ?: 0)
            )
        }
        return arr
    }

    private fun videoItemFromJson(body: JSONObject): YouTubeVideoItem {
        return YouTubeVideoItem(
            url = body.optString("url"),
            title = body.optString("title").ifBlank { "YouTube Video" },
            channelName = body.optString("channelName"),
            channelId = body.optString("channelId"),
            thumbnailUrl = body.optString("thumbnailUrl").takeIf { it.isNotBlank() },
            durationText = body.optString("durationText"),
            subtitleMeta = body.optString("subtitleMeta"),
            isLive = body.optBoolean("isLive", false)
        )
    }

    private suspend fun playOfflineItemOnPlayer(entry: OfflineVideoItem) {
        val video = entry.toYouTubeVideoItem()
        val resumePos = youTubeRepository.getResumePositionMs(video.url)
        val offlineOthers = offlineVideoManager.offlineVideos.value
            .filter { it.videoId != entry.videoId }
            .map { it.toYouTubeVideoItem() }
        withContext(Dispatchers.Main) {
            playerManager.playYouTube(
                video = video,
                options = listOf(
                    com.jaecoo.media.data.YouTubeStreamOption(
                        label = "${entry.qualityLabel} (Offline)",
                        height = 720,
                        videoUrl = "file://${entry.filePath}",
                        audioUrl = null,
                        isHls = false
                    )
                ),
                relatedVideos = offlineOthers,
                initialSeekPositionMs = resumePos,
                isOffline = true
            )
        }
    }

    private fun buildOfflineJsonPayload(): JSONObject {
        val storage = offlineVideoManager.storageInfo.value
        val activeDownloads = offlineVideoManager.activeDownloads.value.values.toList()
        val offlineVideos = offlineVideoManager.offlineVideos.value

        val dlArr = JSONArray()
        activeDownloads.forEach { dl ->
            dlArr.put(
                JSONObject()
                    .put("videoId", dl.videoId)
                    .put("url", dl.url)
                    .put("title", dl.title)
                    .put("progressPercent", dl.progressPercent)
                    .put("downloadedBytes", dl.downloadedBytes)
                    .put("totalBytes", dl.totalBytes)
                    .put("stageLabel", dl.stageLabel)
            )
        }

        val itemsArr = JSONArray()
        offlineVideos.forEach { entry ->
            itemsArr.put(
                JSONObject()
                    .put("videoId", entry.videoId)
                    .put("url", entry.url)
                    .put("title", entry.title)
                    .put("channelName", entry.channelName)
                    .put("thumbnailUrl", entry.thumbnailUrl ?: "")
                    .put("durationText", entry.durationText)
                    .put("qualityLabel", entry.qualityLabel)
                    .put("fileSizeBytes", entry.fileSizeBytes)
                    .put("downloadedAt", entry.downloadedAt)
                    .put("isOfflineSaved", true)
                    .put("isLive", false)
            )
        }

        val storageObj = JSONObject()
            .put("totalBytes", storage.totalBytes)
            .put("freeBytes", storage.freeBytes)
            .put("systemUsedBytes", storage.systemUsedBytes)
            .put("offlineUsedBytes", storage.offlineUsedBytes)
            .put("offlineCount", storage.offlineCount)

        return JSONObject()
            .put("ok", true)
            .put("isOfflineTab", true)
            .put("storage", storageObj)
            .put("activeDownloads", dlArr)
            .put("items", itemsArr)
    }

    private fun parseSelectedPackages(arr: JSONArray?): Set<String>? {
        if (arr == null) return null
        return buildSet {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) add(s)
            }
        }
    }

    private fun buildServiceStatusJson(): JSONObject {
        val st = serviceCenterManager.uiState.value
        val appsArr = JSONArray()
        st.userApps.forEach { a ->
            appsArr.put(
                JSONObject()
                    .put("packageName", a.packageName)
                    .put("label", a.label)
                    .put("isHidden", a.isHidden)
                    .put("sizeMb", a.sizeMb)
                    .put("isCoreApp", a.isCoreApp)
            )
        }
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        val isDirectOwner = runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)
        return JSONObject()
            .put("ok", true)
            .put("apiRevision", 2)
            .put("isDirectOwner", isDirectOwner)
            .put("isBusy", st.isBusy)
            .put("progressText", st.progressText ?: "")
            .put("statusMessage", st.statusMessage ?: "")
            .put("errorMessage", st.errorMessage ?: "")
            .put("userAppsCount", st.userApps.size)
            .put("hiddenAppsCount", st.hiddenAppsCount)
            .put("serviceHiddenCount", st.serviceHiddenCount)
            .put("latestBackupName", st.latestBackupName ?: "")
            .put("latestBackupSizeBytes", st.latestBackupSizeBytes)
            .put("latestBackupAppCount", st.latestBackupAppCount)
            .put("userApps", appsArr)
    }

    private suspend fun installOtaApk(apkFile: File) {
        if (dhizukuAppManager.refreshStatus() == DhizukuStatus.READY) {
            otaStateFlow.value = otaStateFlow.value.copy(
                errorMessage = null,
                statusMessage = "กำลังติดตั้งอัปเดตเงียบผ่าน Dhizuku (Device Owner)..."
            )
            val dhizukuRes = dhizukuAppManager.installApk(
                apkFile = apkFile,
                refreshLauncherAfterUpdate = true
            )
            if (dhizukuRes.isSuccess) {
                otaStateFlow.value = otaStateFlow.value.copy(
                    statusMessage = "ติดตั้งสำเร็จ! กำลังเปิดแอปใหม่...",
                    errorMessage = null
                )
                return
            } else {
                val errMsg = dhizukuRes.exceptionOrNull()?.message.orEmpty()
                if (errMsg.isNotBlank()) {
                    otaStateFlow.value = otaStateFlow.value.copy(
                        errorMessage = "ติดตั้งผ่าน Dhizuku ไม่สำเร็จ: $errMsg",
                        statusMessage = null
                    )
                    return
                }
            }
        }
        appUpdater.launchInstaller(apkFile)
            .onSuccess { msg ->
                otaStateFlow.value = otaStateFlow.value.copy(statusMessage = msg, errorMessage = null)
            }
            .onFailure { err ->
                otaStateFlow.value = otaStateFlow.value.copy(
                    errorMessage = "ไม่สามารถเปิดตัวติดตั้งได้: ${err.message}",
                    statusMessage = null
                )
            }
    }

    private fun buildOtaStatusJson(): JSONObject {
        val st = otaStateFlow.value
        val dhizukuReady = dhizukuAppManager.status.value == DhizukuStatus.READY
        val isDirectOwner = dhizukuAppManager.isDirectDeviceOwner()
        val infoObj = st.updateInfo?.let { info ->
            JSONObject()
                .put("versionName", info.versionName)
                .put("versionCode", info.versionCode ?: JSONObject.NULL)
                .put("apkUrl", info.apkUrl)
                .put("changelog", info.changelog)
                .put("isNewer", info.isNewer)
                .put("isDirectApk", info.isDirectApk)
        } ?: JSONObject.NULL
        return JSONObject()
            .put("ok", true)
            .put("currentVersionName", BuildConfig.VERSION_NAME)
            .put("currentVersionCode", BuildConfig.VERSION_CODE)
            .put("dhizukuReady", dhizukuReady)
            .put("isDirectOwner", isDirectOwner)
            .put("urlInput", st.urlInput)
            .put("isChecking", st.isChecking)
            .put("isDownloading", st.isDownloading)
            .put("downloadProgress", st.downloadProgress)
            .put("updateInfo", infoObj)
            .put("hasDownloadedApk", st.downloadedApk?.exists() == true)
            .put("statusMessage", st.statusMessage ?: "")
            .put("errorMessage", st.errorMessage ?: "")
    }

    private fun writeFileDownloadResponse(socket: Socket, file: File) {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/zip\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Content-Disposition: attachment; filename=\"${file.name}\"\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.US_ASCII))
        FileInputStream(file).use { input ->
            input.copyTo(out, bufferSize = 65_536)
        }
        out.flush()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val body: String,
        val uploadedFile: File? = null,
        val uploadError: String? = null
    )

    private fun readHttpRequest(input: InputStream, output: java.io.OutputStream): ParsedHttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (true) {
            val b = input.read()
            if (b == -1) break
            headerBytes.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            if (headerBytes.size() > 65_536) return null
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }

        val headerStr = headerBytes.toString(Charsets.UTF_8.name())
        val lines = headerStr.split("\r\n")
        val requestLine = lines.firstOrNull()?.trim().orEmpty()
        if (requestLine.isEmpty()) return null

        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val path = rawTarget.substringBefore('?')
        val queryStr = rawTarget.substringAfter('?', "")
        val queryParams = mutableMapOf<String, String>()
        if (queryStr.isNotEmpty()) {
            queryStr.split("&").forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                    val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                    queryParams[k] = v
                }
            }
        }

        var contentLength = 0L
        var expectContinue = false
        lines.drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (key.equals("Content-Length", ignoreCase = true)) {
                    contentLength = value.toLongOrNull() ?: 0L
                } else if (key.equals("Expect", ignoreCase = true) && value.contains("100-continue", ignoreCase = true)) {
                    expectContinue = true
                }
            }
        }

        if (expectContinue) {
            runCatching {
                output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.flush()
            }
        }

        if (path == "/api/service/restore/upload") {
            if (contentLength <= 0L) {
                return ParsedHttpRequest(
                    method,
                    path,
                    queryParams,
                    "",
                    uploadError = "ไม่พบข้อมูลขนาดไฟล์ .zip ที่อัปโหลด (Content-Length ไม่ถูกต้อง)"
                )
            }
            if (!serviceCenterManager.uiState.value.isBusy) {
                context.cacheDir.listFiles { f -> f.isFile && f.name.startsWith("service_upload_") }
                    ?.forEach { runCatching { it.delete() } }
            }
            val usable = context.cacheDir.usableSpace
            if (usable in 1L until (contentLength + 10_485_760L)) {
                val needMb = String.format(java.util.Locale.US, "%.1f", contentLength / (1024.0 * 1024.0))
                val availMb = String.format(java.util.Locale.US, "%.1f", usable / (1024.0 * 1024.0))
                return ParsedHttpRequest(
                    method,
                    path,
                    queryParams,
                    "",
                    uploadError = "พื้นที่ว่างบนรถไม่เพียงพอสำหรับรับไฟล์ ($needMb MB, ว่างอยู่ $availMb MB)"
                )
            }

            val tmpFile = File(context.cacheDir, "service_upload_${System.currentTimeMillis()}.zip")
            val buf = ByteArray(65_536)
            var remaining = contentLength
            try {
                FileOutputStream(tmpFile).use { fos ->
                    while (remaining > 0L) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val r = input.read(buf, 0, toRead)
                        if (r <= 0) break
                        fos.write(buf, 0, r)
                        remaining -= r.toLong()
                    }
                }
            } catch (t: Throwable) {
                runCatching { tmpFile.delete() }
                return ParsedHttpRequest(
                    method,
                    path,
                    queryParams,
                    "",
                    uploadError = "การอัปโหลดขาดช่วงหรือหมดเวลา (${t.message ?: "Network error"}) กรุณาลองใหม่"
                )
            }
            if (remaining > 0L) {
                val received = contentLength - remaining
                val recMb = String.format(java.util.Locale.US, "%.1f", received / (1024.0 * 1024.0))
                val totMb = String.format(java.util.Locale.US, "%.1f", contentLength / (1024.0 * 1024.0))
                runCatching { tmpFile.delete() }
                return ParsedHttpRequest(
                    method,
                    path,
                    queryParams,
                    "",
                    uploadError = "อัปโหลดไฟล์ไม่ครบ ($recMb / $totMb MB) กรุณาลองอัปโหลดใหม่"
                )
            }
            val isZipMagic = runCatching {
                FileInputStream(tmpFile).use { fis ->
                    val sig = ByteArray(2)
                    fis.read(sig) == 2 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
                }
            }.getOrDefault(false)
            if (!isZipMagic) {
                runCatching { tmpFile.delete() }
                return ParsedHttpRequest(
                    method,
                    path,
                    queryParams,
                    "",
                    uploadError = "ไฟล์ที่อัปโหลดไม่ใช่ไฟล์ .zip ที่ถูกต้อง (หัวไฟล์ไม่ใช่ ZIP)"
                )
            }
            return ParsedHttpRequest(method, path, queryParams, "", uploadedFile = tmpFile)
        }

        val body = if (contentLength in 1L..8_388_608L) {
            val len = contentLength.toInt()
            val buf = ByteArray(len)
            var total = 0
            while (total < len) {
                val r = input.read(buf, total, len - total)
                if (r <= 0) break
                total += r
            }
            String(buf, 0, total, Charsets.UTF_8)
        } else {
            ""
        }

        return ParsedHttpRequest(method, path, queryParams, body)
    }

    private fun writeJson(socket: Socket, code: Int, json: JSONObject) {
        writeResponse(
            socket,
            code,
            "application/json; charset=utf-8",
            json.toString().toByteArray(Charsets.UTF_8)
        )
    }

    private fun writeResponse(socket: Socket, code: Int, contentType: String, body: ByteArray) {
        val statusText = when (code) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Internal Server Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $code $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) {
            out.write(body)
        }
        out.flush()
    }

    companion object {
        const val DEFAULT_PORT = 8088
    }
}
