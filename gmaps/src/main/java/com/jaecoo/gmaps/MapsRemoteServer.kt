package com.jaecoo.gmaps

import android.content.Context
import com.jaecoo.gmaps.music.MusicPlayerManager
import com.jaecoo.gmaps.music.SmartTubeAuthManager
import com.jaecoo.gmaps.music.YouTubeMusicRepository
import com.jaecoo.gmaps.nav.AppDisplayMode
import com.jaecoo.gmaps.nav.MapLibreNavController
import com.jaecoo.gmaps.nav.MapsApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class MapsRemoteStatus(
    val isRunning: Boolean = false,
    val port: Int = MapsRemoteServer.DEFAULT_PORT,
    val urls: List<String> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Lightweight embedded HTTP remote server for JaecooGMaps.
 * Uses port 8089 (separate from JaecooMedia's 8088) so both apps never conflict.
 */
class MapsRemoteServer(
    private val context: Context,
    private val controller: GeckoMapsController,
    private val navController: MapLibreNavController,
    private val mapsApiClient: MapsApiClient,
    private val displayModeFlow: StateFlow<AppDisplayMode>,
    private val onSwitchDisplayMode: (AppDisplayMode) -> Unit,
    private val authManager: SmartTubeAuthManager,
    private val musicRepository: YouTubeMusicRepository,
    private val musicPlayer: MusicPlayerManager,
    private val onTogglePopup: () -> Boolean,
    private val onStartTvLogin: () -> Unit
) {
    companion object {
        const val DEFAULT_PORT = 8089
        private val FALLBACK_PORTS = listOf(8089, 8090, 8091, 8092, 8093)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null

    private val _status = MutableStateFlow(MapsRemoteStatus())
    val status: StateFlow<MapsRemoteStatus> = _status.asStateFlow()

    private val htmlBytes: ByteArray by lazy {
        context.assets.open("gmaps_remote.html").use { it.readBytes() }
    }

    fun start() {
        if (serverJob?.isActive == true) {
            refreshAddresses(_status.value.port, running = true)
            return
        }
        serverJob = scope.launch {
            var boundSocket: ServerSocket? = null
            var boundPort = DEFAULT_PORT
            for (candidate in FALLBACK_PORTS) {
                val attempt = runCatching {
                    ServerSocket(candidate).apply { reuseAddress = true }
                }.getOrNull()
                if (attempt != null) {
                    boundSocket = attempt
                    boundPort = candidate
                    break
                }
            }
            if (boundSocket == null) {
                _status.value = MapsRemoteStatus(
                    isRunning = false,
                    errorMessage = "เปิดพอร์ต 8089-8093 ไม่สำเร็จ"
                )
                return@launch
            }
            serverSocket = boundSocket
            refreshAddresses(boundPort, running = true)
            while (!boundSocket.isClosed) {
                val client = runCatching { boundSocket.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }
    }

    fun refreshAddresses(port: Int = _status.value.port, running: Boolean = _status.value.isRunning) {
        val urls = QrCodeHelper.getLocalIpAddresses().map { "http://$it:$port" }
        _status.value = MapsRemoteStatus(isRunning = running, port = port, urls = urls)
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _status.value = MapsRemoteStatus(isRunning = false, port = DEFAULT_PORT)
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 12_000
                val input = s.getInputStream()
                val req = readHttpRequest(input) ?: return
                val path = req.path.substringBefore('?')

                when {
                    req.method == "GET" && path == "/" -> {
                        writeResponse(s, 200, "text/html; charset=utf-8", htmlBytes)
                    }
                    req.method == "GET" && path == "/api/status" -> {
                        writeResponse(s, 200, "application/json; charset=utf-8", buildStatusJson().toByteArray())
                    }
                    req.method == "GET" && path == "/api/playlists" -> {
                        val rawQ = req.path.substringAfter("q=", "").substringBefore('&')
                        val q = if (rawQ.isNotBlank()) {
                            runCatching { URLDecoder.decode(rawQ, StandardCharsets.UTF_8.name()) }.getOrDefault("")
                        } else ""
                        writeResponse(s, 200, "application/json; charset=utf-8", buildPlaylistsJson(q).toByteArray())
                    }
                    req.method == "GET" && path == "/api/maps/search" -> {
                        val rawQ = req.path.substringAfter("q=", "").substringBefore('&')
                        val q = if (rawQ.isNotBlank()) {
                            runCatching { URLDecoder.decode(rawQ, StandardCharsets.UTF_8.name()) }.getOrDefault("")
                        } else ""
                        writeResponse(s, 200, "application/json; charset=utf-8", buildMapsSearchJson(q).toByteArray())
                    }
                    req.method == "POST" && path == "/api/action" -> {
                        val respJson = handleAction(req.bodyText)
                        writeResponse(s, 200, "application/json; charset=utf-8", respJson.toByteArray())
                    }
                    else -> {
                        writeResponse(s, 404, "text/plain; charset=utf-8", "Not found".toByteArray())
                    }
                }
            }
        }
    }

    private fun buildStatusJson(): String {
        val ms = musicPlayer.state.value
        val auth = authManager.accountState.value
        val nav = navController.ui.value
        return JSONObject()
            .put("ok", true)
            .put("url", controller.ui.value.currentUrl)
            .put("displayMode", displayModeFlow.value.name)
            .put("trafficEnabled", nav.trafficEnabled)
            .put("isNavigating", nav.isNavigating)
            .put("activeDestination", nav.selectedPlace?.name ?: "")
            .put("port", _status.value.port)
            .put(
                "music",
                JSONObject()
                    .put("title", ms.currentTrack?.title ?: "")
                    .put("artist", ms.currentTrack?.artist ?: "")
                    .put("isPlaying", ms.isPlaying)
                    .put("isBuffering", ms.isBuffering || ms.isResolvingStream)
                    .put("isPopupActive", ms.isPopupActive)
            )
            .put(
                "auth",
                JSONObject()
                    .put("isLoggedIn", auth.isLoggedIn)
                    .put("accountName", auth.accountName ?: "")
                    .put("accountEmail", auth.accountEmail ?: "")
                    .put("isStartingLogin", auth.isStartingLogin)
                    .put("isPollingLogin", auth.isPollingLogin)
                    .put("userCode", auth.userCode ?: "")
                    .put("verificationUrl", auth.verificationUrl ?: "")
                    .put("authError", auth.authError ?: "")
            )
            .toString()
    }

    private fun buildPlaylistsJson(query: String): String {
        val list = runBlocking {
            musicRepository.loadPlaylists(query.takeIf { it.isNotBlank() }).getOrDefault(emptyList())
        }
        val arr = JSONArray()
        list.forEach { pl ->
            arr.put(
                JSONObject()
                    .put("playlistId", pl.playlistId)
                    .put("url", pl.url)
                    .put("title", pl.title)
                    .put("author", pl.author)
                    .put("trackCountText", pl.trackCountText)
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("playlists", arr)
            .toString()
    }

    private fun buildMapsSearchJson(query: String): String {
        val q = query.trim()
        if (q.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "กรุณาระบุคำค้นหา").toString()
        }
        val st = navController.ui.value
        val res = runBlocking {
            mapsApiClient.searchPlaces(q, st.currentLat, st.currentLon)
        }
        val list = res.getOrDefault(emptyList())
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("address", p.address)
                    .put("lat", p.lat)
                    .put("lon", p.lon)
                    .put("source", p.source)
                    .put("distanceText", p.distanceText())
            )
        }
        return JSONObject()
            .put("ok", res.isSuccess)
            .put("error", res.exceptionOrNull()?.message ?: "")
            .put("results", arr)
            .toString()
    }

    private fun handleAction(bodyText: String): String {
        val json = runCatching { JSONObject(bodyText) }.getOrNull()
            ?: return JSONObject().put("ok", false).put("message", "ข้อมูลไม่ถูกต้อง").toString()

        val action = json.optString("action")
        return when (action) {
            "nav_to_coords" -> {
                val lat = json.optDouble("lat", Double.NaN)
                val lon = json.optDouble("lon", Double.NaN)
                val name = json.optString("name", "ปลายทาง").ifBlank { "ปลายทาง" }
                if (lat.isNaN() || lon.isNaN()) {
                    JSONObject().put("ok", false).put("message", "พิกัดไม่ถูกต้อง").toString()
                } else {
                    scope.launch(Dispatchers.Main) {
                        onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                        navController.routeToCoordinates(lat, lon, name)
                    }
                    JSONObject().put("ok", true).put("message", "กำลังนำทางไปยัง \"$name\" บนแผนที่ลื่น").toString()
                }
            }
            "switch_mode" -> {
                val modeName = json.optString("mode").lowercase()
                val target = when (modeName) {
                    "google_web" -> AppDisplayMode.GOOGLE_WEB
                    "browser" -> AppDisplayMode.BROWSER
                    else -> AppDisplayMode.MAPLIBRE
                }
                scope.launch(Dispatchers.Main) { onSwitchDisplayMode(target) }
                JSONObject().put("ok", true).put("message", "สลับโหมดหน้าจอบนรถแล้ว").toString()
            }
            "toggle_traffic" -> {
                scope.launch(Dispatchers.Main) { navController.toggleTraffic() }
                JSONObject().put("ok", true).put("message", "สลับการแสดงเส้นรถติด (TomTom Traffic) แล้ว").toString()
            }
            "search" -> {
                val q = json.optString("query").trim()
                if (q.isEmpty()) {
                    JSONObject().put("ok", false).put("message", "กรุณาพิมพ์สถานที่ก่อน").toString()
                } else {
                    val direct = MapsApiClient.parseGoogleMapsCoordinates(q)
                    if (direct != null) {
                        scope.launch(Dispatchers.Main) {
                            onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                            navController.routeToCoordinates(direct.lat, direct.lon, direct.label)
                        }
                        JSONObject().put("ok", true).put("message", "ส่งพิกัดเข้า MapLibre แล้ว").toString()
                    } else if (q.startsWith("http://") || q.startsWith("https://")) {
                        scope.launch {
                            val resolved = mapsApiClient.resolveGoogleUrlOrText(q)
                            if (resolved != null) {
                                launch(Dispatchers.Main) {
                                    onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                                    navController.routeToCoordinates(resolved.lat, resolved.lon, resolved.label)
                                }
                            } else {
                                launch(Dispatchers.Main) { onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB) }
                                controller.openPlaceOrLinkOnMain(q, navigate = false)
                            }
                        }
                        JSONObject().put("ok", true).put("message", "กำลังแกะพิกัดจากลิงก์ Google Maps...").toString()
                    } else {
                        scope.launch(Dispatchers.Main) {
                            onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                            navController.search(q)
                        }
                        JSONObject().put("ok", true).put("message", "กำลังค้นหา \"$q\" บนแผนที่รถ").toString()
                    }
                }
            }
            "navigate" -> {
                val q = json.optString("query").trim()
                if (q.isEmpty()) {
                    JSONObject().put("ok", false).put("message", "กรุณาพิมพ์จุดหมายก่อน").toString()
                } else {
                    scope.launch {
                        val resolved = mapsApiClient.resolveGoogleUrlOrText(q)
                        if (resolved != null) {
                            launch(Dispatchers.Main) {
                                onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                                navController.routeToCoordinates(resolved.lat, resolved.lon, resolved.label)
                            }
                        } else {
                            val st = navController.ui.value
                            val first = mapsApiClient.searchPlaces(q, st.currentLat, st.currentLon).getOrNull()?.firstOrNull()
                            if (first != null) {
                                launch(Dispatchers.Main) {
                                    onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                                    navController.selectAndRoute(first)
                                }
                            } else {
                                launch(Dispatchers.Main) { onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB) }
                                controller.openPlaceOrLinkOnMain(q, navigate = true)
                            }
                        }
                    }
                    JSONObject().put("ok", true).put("message", "กำลังคำนวณเส้นทางไป \"$q\" บนจอรถ").toString()
                }
            }
            "type" -> {
                val text = json.optString("text")
                val fieldHint = json.optString("fieldHint", "auto")
                val submit = json.optBoolean("submit", false)
                val dispatched = controller.sendRemoteTextOnMain(text, submit, fieldHint)
                if (dispatched) {
                    JSONObject().put("ok", true).put("message", "ส่งข้อความเข้าหน้าจอรถแล้ว").toString()
                } else {
                    JSONObject()
                        .put("ok", false)
                        .put("message", "หน้าจอยังไม่พร้อมรับข้อความ กรุณาเปิดหน้า Login หรือ Maps ก่อน")
                        .toString()
                }
            }
            "open_login" -> {
                scope.launch(Dispatchers.Main) { onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB) }
                controller.loadGoogleLoginOnMain()
                JSONObject().put("ok", true).put("message", "กำลังเปิดหน้าบัญชี Google บนจอรถ").toString()
            }
            "open_maps" -> {
                scope.launch(Dispatchers.Main) { onSwitchDisplayMode(AppDisplayMode.MAPLIBRE) }
                JSONObject().put("ok", true).put("message", "เปิดแผนที่หลัก MapLibre บนจอรถแล้ว").toString()
            }
            "open_browser" -> {
                val url = json.optString("url").trim()
                scope.launch(Dispatchers.Main) { onSwitchDisplayMode(AppDisplayMode.BROWSER) }
                if (url.isNotEmpty()) {
                    controller.openBrowserUrlOnMain(url)
                    JSONObject().put("ok", true).put("message", "กำลังเปิดเว็บไซต์ \"$url\" บนจอรถ").toString()
                } else {
                    controller.openBrowserHomeOnMain()
                    JSONObject().put("ok", true).put("message", "เปิดหน้าเว็บเบราว์เซอร์บนจอรถแล้ว").toString()
                }
            }
            "back" -> {
                controller.goBackOnMain()
                JSONObject().put("ok", true).put("message", "ย้อนกลับบนจอรถแล้ว").toString()
            }
            "forward" -> {
                controller.goForwardOnMain()
                JSONObject().put("ok", true).put("message", "ไปข้างหน้าบนจอรถแล้ว").toString()
            }
            "reload" -> {
                controller.reloadOnMain()
                JSONObject().put("ok", true).put("message", "รีเฟรชหน้าจอบนรถแล้ว").toString()
            }
            "music_play_query" -> {
                val q = json.optString("query").trim()
                val queueOnly = json.optBoolean("queueOnly", false)
                if (q.isEmpty()) {
                    JSONObject().put("ok", false).put("message", "กรุณาพิมพ์ชื่อเพลงหรือวางลิงก์").toString()
                } else {
                    scope.launch {
                        if (!queueOnly && musicRepository.isPlaylistUrl(q)) {
                            val (_, plTracks) = musicRepository.loadPlaylistTracks(q).getOrNull() ?: return@launch
                            if (plTracks.isNotEmpty()) {
                                launch(Dispatchers.Main) { musicPlayer.playPlaylist(plTracks, 0) }
                            }
                            return@launch
                        }
                        val tracks = musicRepository.searchMusic(q).getOrDefault(emptyList())
                        val first = tracks.firstOrNull()
                        if (first != null) {
                            launch(Dispatchers.Main) {
                                if (queueOnly) {
                                    musicPlayer.enqueueTrack(first)
                                } else {
                                    musicPlayer.playTrack(first, tracks)
                                }
                            }
                        }
                    }
                    JSONObject()
                        .put("ok", true)
                        .put("message", if (queueOnly) "กำลังค้นหาและเพิ่ม \"$q\" เข้าคิว" else "กำลังค้นหาและเล่น \"$q\" บนรถ")
                        .toString()
                }
            }
            "music_play_playlist" -> {
                val urlOrId = json.optString("url").ifBlank { json.optString("playlistId") }.trim()
                if (urlOrId.isEmpty()) {
                    JSONObject().put("ok", false).put("message", "ไม่พบรหัสเพลย์ลิสต์").toString()
                } else {
                    scope.launch {
                        val (_, plTracks) = musicRepository.loadPlaylistTracks(urlOrId).getOrNull() ?: return@launch
                        if (plTracks.isNotEmpty()) {
                            launch(Dispatchers.Main) {
                                musicPlayer.playPlaylist(plTracks, 0)
                            }
                        }
                    }
                    JSONObject().put("ok", true).put("message", "กำลังโหลดและเล่นเพลย์ลิสต์บนจอรถ").toString()
                }
            }
            "music_toggle" -> {
                scope.launch(Dispatchers.Main) { musicPlayer.togglePlayPause() }
                JSONObject().put("ok", true).put("message", "สลับเล่น/พักเพลงแล้ว").toString()
            }
            "music_next" -> {
                scope.launch(Dispatchers.Main) { musicPlayer.playNext() }
                JSONObject().put("ok", true).put("message", "ข้ามไปเพลงถัดไป").toString()
            }
            "music_prev" -> {
                scope.launch(Dispatchers.Main) { musicPlayer.playPrevious() }
                JSONObject().put("ok", true).put("message", "ย้อนไปเพลงก่อนหน้า").toString()
            }
            "music_stop" -> {
                scope.launch(Dispatchers.Main) { musicPlayer.stopAndClear() }
                JSONObject().put("ok", true).put("message", "หยุดเล่นเพลงแล้ว").toString()
            }
            "music_popup_toggle" -> {
                val ok = onTogglePopup()
                JSONObject()
                    .put("ok", ok)
                    .put(
                        "message",
                        if (ok) "สลับหน้าต่าง Popup แล้ว" else "กรุณาอนุญาตสิทธิ์แสดงบนแอปอื่น (Appear on top) บนจอรถก่อน"
                    )
                    .toString()
            }
            "music_login_start" -> {
                onStartTvLogin()
                JSONObject().put("ok", true).put("message", "กำลังขอรหัส TV Code จาก Google...").toString()
            }
            "music_login_cancel" -> {
                authManager.cancelLogin()
                JSONObject().put("ok", true).put("message", "ยกเลิกการขอรหัสแล้ว").toString()
            }
            "music_sign_out" -> {
                authManager.signOut()
                JSONObject().put("ok", true).put("message", "ออกจากระบบ YouTube Music แล้ว").toString()
            }
            else -> JSONObject().put("ok", false).put("message", "ไม่รู้จักคำสั่ง $action").toString()
        }
    }

    private data class HttpReq(val method: String, val path: String, val bodyText: String)

    private fun readHttpRequest(input: InputStream): HttpReq? {
        val headerBuf = ByteArrayOutputStream()
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            headerBuf.write(b)
            if (headerBuf.size() > 64 * 1024) return null
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        val headerStr = headerBuf.toString(Charsets.UTF_8.name())
        val lines = headerStr.split("\r\n")
        val first = lines.firstOrNull()?.split(" ") ?: return null
        if (first.size < 2) return null
        val method = first[0].uppercase()
        val path = first[1]

        var contentLength = 0
        for (line in lines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx > 0 && line.substring(0, idx).trim().equals("Content-Length", ignoreCase = true)) {
                contentLength = line.substring(idx + 1).trim().toIntOrNull() ?: 0
            }
        }
        val bodyBytes = if (contentLength in 1..(1024 * 1024)) {
            val buf = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = input.read(buf, read, contentLength - read)
                if (n < 0) break
                read += n
            }
            buf.copyOf(read)
        } else {
            ByteArray(0)
        }
        return HttpReq(method, path, String(bodyBytes, Charsets.UTF_8))
    }

    private fun writeResponse(socket: Socket, code: Int, contentType: String, body: ByteArray) {
        val statusText = when (code) {
            200 -> "OK"
            404 -> "Not Found"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }
}
