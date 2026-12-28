package com.jaecoo.studio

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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.prefs.Preferences

enum class StudioPane(val title: String, val iconLabel: String) {
    OVERVIEW("Studio Canvas", "✦"),
    SYSTEM_GMAPS("System Maps (/system)", "🗺️"),
    SERVICE("Backup & Service", "🔧"),
    MEDIA("M3U / Media Deck", "📺"),
    ANDROID("มือถือ Android", "📱"),
    TERMINAL("ADB Shell", "⌨")
}

data class SvcAppItem(
    val packageName: String,
    val label: String,
    val isHidden: Boolean,
    val sizeMb: Double,
    val isCoreApp: Boolean = false
)

data class M3uProfileItem(
    val id: String,
    val name: String,
    val location: String,
    val isLocalFile: Boolean,
    val channelCount: Int,
    val updatedAt: Long
)

data class StudioUiState(
    val activePane: StudioPane = StudioPane.OVERVIEW,
    val lang: StudioLang = StudioLangStore.load(),
    val isDark: Boolean = true,
    val ipInput: String = "",
    val adbReady: Boolean = false,
    val adbPath: String = "",
    val isScanning: Boolean = false,
    val isBusy: Boolean = false,
    val isConnected: Boolean = false,
    val adbOnline: Boolean = false,
    val adbState: String = "closed",
    val httpOnline: Boolean = false,
    val carModel: String = "",
    val carSdk: String = "",
    val jaecooVersion: String = "",
    val isDirectOwner: Boolean = false,
    val discovered: List<AdbBridge.ScanHit> = emptyList(),
    val statusToast: String? = null,
    val logs: List<String> = emptyList(),
    // Service Center state
    val svcBusy: Boolean = false,
    val svcProgressText: String? = null,
    val svcStatusMsg: String? = null,
    val svcErrorMsg: String? = null,
    val svcApps: List<SvcAppItem> = emptyList(),
    val svcSelectedPkgs: Set<String> = emptySet(),
    val svcKnownPkgs: Set<String> = emptySet(),
    val svcAutoBackup: Boolean = true,
    val svcLatestBackupName: String = "",
    val svcLatestBackupSizeBytes: Long = 0L,
    val svcLatestBackupCount: Int = 0,
    val transferPercent: Int? = null,
    val transferText: String? = null,
    val isUploadingZip: Boolean = false,
    // Provision / Auto-install live progress
    val deployActive: Boolean = false,
    val deployPercent: Float = 0f,
    val deployTitle: String = "",
    val deployDetail: String = "",
    val deployStepNotes: List<String> = emptyList(),
    val deployResultMsg: String? = null,
    val deployIsError: Boolean = false,
    // Media Deck state
    val nowTitle: String = "ยังไม่ได้เล่นสื่อ",
    val nowSubtitle: String = "เชื่อมต่อ WIFI : 8088 เพื่อควบคุมการเล่น",
    val m3uProfiles: List<M3uProfileItem> = emptyList(),
    // System-mod Google Maps (/system) state
    val sysModBusy: Boolean = false,
    val sysModStatus: AdbBridge.SystemModStatus? = null,
    val sysModMsg: String? = null,
    val sysModIsError: Boolean = false,
    val sysWebViewPath: String = "",
    val sysMicroGCorePath: String = "",
    val sysMicroGProxyPath: String = "",
    val sysGmapsPath: String = "",
    val sysRebootAfter: Boolean = true,
    val svcCleanSystemMod: Boolean = true
)

class StudioViewModel {
    private val runtimeDir = File(System.getProperty("user.home"), ".jaecoo-studio").apply { mkdirs() }
    private val adbFile = AdbBridge.resolveBundledAdb(runtimeDir)
    val bridge = AdbBridge(runtimeDir, adbFile)

    private val prefs = Preferences.userNodeForPackage(StudioViewModel::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _ui = MutableStateFlow(
        StudioUiState(
            ipInput = prefs.get("last_ip", ""),
            adbReady = bridge.isAdbAvailable(),
            adbPath = bridge.getAdbPath(),
            logs = bridge.getLogs()
        )
    )
    val ui: StateFlow<StudioUiState> = _ui.asStateFlow()

    private val uploadCancelFlag = AtomicBoolean(false)
    private var svcPollJob: Job? = null

    init {
        scope.launch {
            while (isActive) {
                _ui.update { it.copy(logs = bridge.getLogs()) }
                delay(1_200L)
            }
        }
        val saved = _ui.value.ipInput.trim()
        if (saved.isNotEmpty()) {
            connectBothChannels()
        }
    }

    fun selectPane(pane: StudioPane) {
        _ui.update { it.copy(activePane = pane) }
        if (pane == StudioPane.SERVICE) refreshServiceStatus()
        if (pane == StudioPane.MEDIA) refreshMediaState()
        if (pane == StudioPane.SYSTEM_GMAPS && _ui.value.adbOnline && _ui.value.sysModStatus == null) {
            checkSystemModCapability()
        }
    }

    fun toggleTheme() {
        _ui.update { it.copy(isDark = !it.isDark) }
    }

    fun toggleLang() {
        val next = if (_ui.value.lang == StudioLang.TH) StudioLang.EN else StudioLang.TH
        StudioLangStore.save(next)
        _ui.update {
            it.copy(
                lang = next,
                nowTitle = if (it.nowTitle == "ยังไม่ได้เล่นสื่อ" || it.nowTitle == "No media playing") {
                    if (next == StudioLang.EN) "No media playing" else "ยังไม่ได้เล่นสื่อ"
                } else it.nowTitle,
                nowSubtitle = if (it.nowSubtitle == "เชื่อมต่อ WIFI : 8088 เพื่อควบคุมการเล่น" || it.nowSubtitle == "Connect WIFI : 8088 to control playback") {
                    if (next == StudioLang.EN) "Connect WIFI : 8088 to control playback" else "เชื่อมต่อ WIFI : 8088 เพื่อควบคุมการเล่น"
                } else it.nowSubtitle
            )
        }
    }

    fun updateIp(ip: String) {
        prefs.put("last_ip", ip.trim())
        _ui.update { it.copy(ipInput = ip) }
    }

    fun clearLogs() {
        bridge.clearLogs()
        _ui.update { it.copy(logs = emptyList()) }
    }

    fun exportLogsTo(file: File) {
        scope.launch {
            val st = _ui.value
            val meta = linkedMapOf(
                "CarIP" to st.ipInput.ifBlank { "-" },
                "ADBOnline" to st.adbOnline.toString(),
                "ADBState" to st.adbState,
                "HTTPOnline" to st.httpOnline.toString(),
                "CarModel" to st.carModel.ifBlank { "-" },
                "AndroidSDK" to st.carSdk.ifBlank { "-" },
                "JaecooMedia" to st.jaecooVersion.ifBlank { "-" },
                "DeviceOwner" to if (st.isDirectOwner) "Direct" else "None"
            )
            runCatching {
                bridge.exportLogsToFile(file, meta)
            }.onSuccess {
                _ui.update { it.copy(logs = bridge.getLogs(), statusToast = "บันทึก Log สำเร็จ: ${file.name}") }
            }.onFailure { err ->
                toast("บันทึก Log ไม่สำเร็จ: ${err.message}")
            }
        }
    }

    fun dismissToast() {
        _ui.update { it.copy(statusToast = null) }
    }

    fun dismissDeployResult() {
        _ui.update { it.copy(deployResultMsg = null, deployStepNotes = emptyList(), deployIsError = false) }
    }

    private fun toast(msg: String) {
        _ui.update { it.copy(statusToast = msg) }
    }

    fun scanWifiDevices() {
        if (_ui.value.isScanning) return
        scope.launch {
            _ui.update { it.copy(isScanning = true, statusToast = "กำลังสแกนหารถในวง Wi-Fi / Hotspot...") }
            val hits = bridge.scanLocalSubnets()
            _ui.update {
                it.copy(
                    isScanning = false,
                    discovered = hits,
                    logs = bridge.getLogs(),
                    statusToast = if (hits.isEmpty()) "ไม่พบอุปกรณ์พอร์ต 5555/8088 — กรอก IP รถโดยตรง" else "พบ ${hits.size} อุปกรณ์"
                )
            }
            if (hits.isNotEmpty()) {
                pickScannedDevice(hits.first().ip())
            }
        }
    }

    fun pickScannedDevice(ip: String) {
        updateIp(ip)
        connectBothChannels()
    }

    fun connectBothChannels() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) {
            toast("กรุณากรอก IP ของจอรถก่อน")
            return
        }
        scope.launch {
            _ui.update { it.copy(isBusy = true, statusToast = "กำลังเชื่อมต่อรถ $ip...") }

            // Phase 1: Fast TCP port probe so WIFI : 8088 & connection status turn green immediately
            val quickProbe = bridge.probeHost(ip)
            var preHttpStarted = false
            if (quickProbe != null && (quickProbe.httpOpen() || quickProbe.adbOpen())) {
                _ui.update {
                    it.copy(
                        isConnected = true,
                        httpOnline = quickProbe.httpOpen(),
                        adbState = if (quickProbe.adbOpen() && !it.adbOnline) "connecting" else it.adbState
                    )
                }
                if (quickProbe.httpOpen()) {
                    preHttpStarted = true
                    refreshServiceStatus()
                    refreshMediaState()
                }
            }

            // Phase 2: Full ADB handshake + telemetry (non-blocking timeout in AdbBridge)
            val tel = bridge.fetchDeviceTelemetry(ip)
            val adbState = tel["adbState"].orEmpty().ifBlank { "closed" }
            val adbOk = adbState == "device"
            val httpOk = tel["httpReachable"] == "true"
            val connected = adbOk || httpOk
            val ownerRaw = tel["deviceOwner"].orEmpty()
            _ui.update {
                it.copy(
                    isBusy = false,
                    isConnected = connected,
                    adbOnline = adbOk,
                    adbState = adbState,
                    httpOnline = httpOk,
                    carModel = tel["model"].orEmpty(),
                    carSdk = tel["sdk"].orEmpty(),
                    jaecooVersion = tel["jaecooVersion"].orEmpty(),
                    isDirectOwner = ownerRaw.contains("com.jaecoo.media"),
                    logs = bridge.getLogs(),
                    statusToast = if (connected) {
                        "เชื่อมต่อรถ $ip แล้ว (ADB: ${if (adbOk) "ON" else adbState} • WIFI: ${if (httpOk) "ON" else "OFF"})"
                    } else {
                        "ไม่พบรถที่ $ip — กรุณาเช็ก Wi-Fi หรือเลข IP อีกครั้ง"
                    }
                )
            }
            if (httpOk && !preHttpStarted) {
                refreshServiceStatus()
                refreshMediaState()
            }
        }
    }

    fun disconnectCar() {
        val ip = _ui.value.ipInput.trim()
        uploadCancelFlag.set(true)
        svcPollJob?.cancel()
        scope.launch {
            if (ip.isNotEmpty() && _ui.value.adbOnline) {
                bridge.disconnectWifiAdb(ip)
            }
            bridge.log("SYS", "Disconnected from ${ip.ifBlank { "car" }}")
            _ui.update {
                it.copy(
                    isBusy = false,
                    isConnected = false,
                    adbOnline = false,
                    adbState = "closed",
                    httpOnline = false,
                    carModel = "",
                    carSdk = "",
                    jaecooVersion = "",
                    isDirectOwner = false,
                    svcBusy = false,
                    svcProgressText = null,
                    svcStatusMsg = null,
                    svcErrorMsg = null,
                    svcApps = emptyList(),
                    svcSelectedPkgs = emptySet(),
                    svcKnownPkgs = emptySet(),
                    svcLatestBackupName = "",
                    svcLatestBackupSizeBytes = 0L,
                    svcLatestBackupCount = 0,
                    nowTitle = "ยังไม่ได้เล่นสื่อ",
                    nowSubtitle = "เชื่อมต่อ WIFI : 8088 เพื่อควบคุมการเล่น",
                    m3uProfiles = emptyList(),
                    logs = bridge.getLogs(),
                    statusToast = "เลิกเชื่อมต่อกับรถแล้ว"
                )
            }
        }
    }

    fun connectAdbOnly() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update { it.copy(isBusy = true, statusToast = "กำลังเชื่อมต่อ ADB :5555...") }
            val res = bridge.connectWifiAdb(ip)
            _ui.update {
                it.copy(
                    isBusy = false,
                    logs = bridge.getLogs(),
                    statusToast = if (res.ok()) "เชื่อมต่อ ADB สำเร็จ" else res.output()
                )
            }
            connectBothChannels()
        }
    }

    fun installBundled(which: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast(if (_ui.value.lang == StudioLang.EN) "Please enter car IP first" else "กรุณากรอก IP รถก่อน")
        val apk = bridge.resolveBundledApkFile(which)
        if (apk == null || !apk.exists()) {
            _ui.update {
                it.copy(
                    statusToast = if (it.lang == StudioLang.EN) "Bundled APK file not found" else "ไม่พบไฟล์ APK ที่ฝังไว้ในโปรแกรม"
                )
            }
            return
        }
        launchSingleApkInstall(ip, apk)
    }

    fun installCustomApk(file: File) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast(if (_ui.value.lang == StudioLang.EN) "Please enter car IP first" else "กรุณากรอก IP รถก่อน")
        if (!file.exists()) {
            val isEn = _ui.value.lang == StudioLang.EN
            return toast(if (isEn) "File not found: ${file.name}" else "ไม่พบไฟล์ ${file.name}")
        }
        launchSingleApkInstall(ip, file)
    }

    private fun launchSingleApkInstall(ip: String, apk: File) {
        scope.launch {
            val isEn = _ui.value.lang == StudioLang.EN
            _ui.update {
                it.copy(
                    isBusy = true,
                    deployActive = true,
                    deployPercent = 0f,
                    deployTitle = if (isEn) "Installing ${apk.name}" else "กำลังติดตั้ง ${apk.name}",
                    deployDetail = if (isEn) "Preparing Wi-Fi ADB upload..." else "กำลังเตรียมส่งไฟล์ผ่าน Wi-Fi ADB...",
                    deployStepNotes = listOf(if (isEn) "⏳ Preparing ${apk.name}..." else "⏳ กำลังเตรียมส่ง ${apk.name}..."),
                    deployResultMsg = null,
                    deployIsError = false,
                    statusToast = if (isEn) "Installing ${apk.name} to $ip..." else "กำลังติดตั้ง ${apk.name} ไปยัง $ip..."
                )
            }
            val res = installApkWithLiveProgress(ip, apk, 0f, 1f)
            val ok = res.ok() && res.output().contains("Success", ignoreCase = true)
            val enNow = _ui.value.lang == StudioLang.EN
            val msg = if (ok) {
                if (enNow) "Installed ${apk.name} successfully!" else "ติดตั้ง ${apk.name} ลงจอรถสำเร็จ!"
            } else {
                if (enNow) "Failed to install ${apk.name}: ${res.output()}" else "ติดตั้ง ${apk.name} ไม่สำเร็จ: ${res.output()}"
            }
            _ui.update {
                it.copy(
                    isBusy = false,
                    deployActive = false,
                    deployPercent = if (ok) 1f else 0f,
                    deployStepNotes = listOf(
                        if (ok) (if (enNow) "✓ Installed ${apk.name}" else "✓ ติดตั้ง ${apk.name} สำเร็จ")
                        else "✗ ${res.output()}"
                    ),
                    deployResultMsg = msg,
                    deployIsError = !ok,
                    logs = bridge.getLogs(),
                    statusToast = msg
                )
            }
            connectBothChannels()
        }
    }

    private fun installApkWithLiveProgress(
        ip: String,
        apk: File,
        startFraction: Float,
        endFraction: Float,
        completedSteps: List<String> = emptyList(),
        stepPrefix: String = ""
    ): AdbBridge.CmdResult {
        return bridge.installApk(ip, apk) { overallPercent, stage, sentBytes, totalBytes, mbps ->
            val isEn = _ui.value.lang == StudioLang.EN
            val mapped = (startFraction + (endFraction - startFraction) * (overallPercent.coerceIn(0, 100) / 100f))
                .coerceIn(0f, 1f)
            val sentMb = sentBytes / (1024.0 * 1024.0)
            val totalMb = totalBytes / (1024.0 * 1024.0)
            val detail: String
            val note: String
            if (stage == AdbBridge.STAGE_UPLOAD) {
                val uploadPct = ((overallPercent.coerceIn(0, 85) * 100f) / 85f).toInt().coerceIn(0, 100)
                detail = if (isEn) {
                    String.format(
                        java.util.Locale.US,
                        "Uploading %s via Wi-Fi ADB: %.1f / %.1f MB (%.1f MB/s)",
                        apk.name, sentMb, totalMb, mbps
                    )
                } else {
                    String.format(
                        java.util.Locale.US,
                        "กำลังส่งไฟล์ %s ผ่าน Wi-Fi ADB: %.1f / %.1f MB (%.1f MB/s)",
                        apk.name, sentMb, totalMb, mbps
                    )
                }
                note = if (isEn) {
                    String.format(java.util.Locale.US, "⏳ %sUploading %s (%d%% • %.1f/%.1f MB)", stepPrefix, apk.name, uploadPct, sentMb, totalMb)
                } else {
                    String.format(java.util.Locale.US, "⏳ %sกำลังส่ง %s (%d%% • %.1f/%.1f MB)", stepPrefix, apk.name, uploadPct, sentMb, totalMb)
                }
            } else {
                detail = if (isEn) {
                    "Installing ${apk.name} on car head-unit ($overallPercent%)..."
                } else {
                    "กำลังติดตั้ง ${apk.name} ลงจอรถ ($overallPercent%)..."
                }
                note = if (isEn) {
                    "⏳ ${stepPrefix}Installing ${apk.name} on head-unit ($overallPercent%)..."
                } else {
                    "⏳ ${stepPrefix}กำลังติดตั้ง ${apk.name} ลงจอรถ ($overallPercent%)..."
                }
            }
            _ui.update {
                it.copy(
                    deployPercent = mapped,
                    deployDetail = detail,
                    deployStepNotes = completedSteps + note
                )
            }
        }
    }

    fun provisionDeviceOwner() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    deployActive = true,
                    deployPercent = 0.5f,
                    deployTitle = "กำลังตั้ง Device Owner & สิทธิ์ระบบ",
                    deployDetail = "กำลังรัน dpm set-device-owner + Overlay + Usage Stats + Battery Whitelist...",
                    deployStepNotes = listOf("⏳ กำลังตั้งค่า Device Owner และสิทธิ์ทั้งหมด..."),
                    deployResultMsg = null,
                    deployIsError = false,
                    statusToast = "กำลังตั้ง Device Owner และสิทธิ์ระบบ..."
                )
            }
            val res = bridge.setupDeviceOwnerAndPermissions(ip)
            val out = res.output()
            val ok = res.ok() || out.contains("Active admin set", ignoreCase = true) || out.contains("already", ignoreCase = true)
            val msg = if (ok) "ตั้งสิทธิ์ Device Owner และสิทธิ์ระบบครบชุดสำเร็จ!" else "ตั้งสิทธิ์ไม่สำเร็จ — ดูรายละเอียดใน Telemetry ด้านขวา"
            _ui.update {
                it.copy(
                    isBusy = false,
                    deployActive = false,
                    deployPercent = if (ok) 1f else 0f,
                    deployStepNotes = listOf(if (ok) "✓ ตั้ง Device Owner + Overlay + Usage Stats + Battery สำเร็จ" else "✗ $out"),
                    deployResultMsg = msg,
                    deployIsError = !ok,
                    logs = bridge.getLogs(),
                    statusToast = msg
                )
            }
            connectBothChannels()
        }
    }

    fun deployAllInOne() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            val steps = mutableListOf<String>()
            val target = AdbBridge.normalizeTarget(ip)

            // Step 1: Connect ADB Wi-Fi
            _ui.update {
                it.copy(
                    isBusy = true,
                    deployActive = true,
                    deployPercent = 0.15f,
                    deployTitle = "กำลังติดตั้งครบชุดอัตโนมัติ (ขั้นตอน 1/4)",
                    deployDetail = "กำลังเชื่อมต่อ Wi-Fi ADB ($target)...",
                    deployStepNotes = listOf("⏳ 1/4 เชื่อมต่อ Wi-Fi ADB ($target)..."),
                    deployResultMsg = null,
                    deployIsError = false,
                    statusToast = "1/4 กำลังเชื่อมต่อ ADB Wi-Fi..."
                )
            }
            bridge.connectWifiAdb(ip)
            val adbState = bridge.getAdbDeviceState(target)
            if (adbState != "device") {
                val err = "1/4 เชื่อมต่อ Wi-Fi ADB ไม่สำเร็จ (สถานะ: $adbState) — กรุณาเปิด Wireless/Network ADB บนจอรถแล้วลองใหม่"
                _ui.update {
                    it.copy(
                        isBusy = false,
                        deployActive = false,
                        deployPercent = 0f,
                        deployStepNotes = listOf("✗ 1/4 เชื่อมต่อ ADB ไม่สำเร็จ ($adbState)"),
                        deployResultMsg = err,
                        deployIsError = true,
                        logs = bridge.getLogs(),
                        statusToast = err
                    )
                }
                return@launch
            }
            steps.add("✓ 1/4 เชื่อมต่อ Wi-Fi ADB ($target) สำเร็จ")

            // Step 2: Install JaecooMedia APK
            val apk = bridge.resolveBundledApkFile("media")
            if (apk == null || !apk.exists()) {
                val err = "2/4 ไม่พบไฟล์ JaecooMedia APK ที่ฝังไว้ในโปรแกรม"
                _ui.update {
                    it.copy(
                        isBusy = false,
                        deployActive = false,
                        deployStepNotes = steps + "✗ $err",
                        deployResultMsg = err,
                        deployIsError = true,
                        logs = bridge.getLogs(),
                        statusToast = err
                    )
                }
                return@launch
            }
            _ui.update {
                val isEn = it.lang == StudioLang.EN
                it.copy(
                    deployPercent = 0.20f,
                    deployTitle = if (isEn) "Auto Full Install (Step 2/4)" else "กำลังติดตั้งครบชุดอัตโนมัติ (ขั้นตอน 2/4)",
                    deployDetail = if (isEn) "Preparing ${apk.name} upload..." else "กำลังเตรียมส่ง ${apk.name} ผ่าน Wi-Fi ADB...",
                    deployStepNotes = steps + "⏳ 2/4 กำลังเตรียมส่ง ${apk.name}...",
                    statusToast = "2/4 กำลังติดตั้ง ${apk.name}..."
                )
            }
            val insRes = installApkWithLiveProgress(
                ip = ip,
                apk = apk,
                startFraction = 0.20f,
                endFraction = 0.70f,
                completedSteps = steps.toList(),
                stepPrefix = "2/4 "
            )
            val insOk = insRes.ok() && insRes.output().contains("Success", ignoreCase = true)
            if (!insOk) {
                val err = "2/4 ติดตั้ง ${apk.name} ไม่สำเร็จ: ${insRes.output()}"
                _ui.update {
                    it.copy(
                        isBusy = false,
                        deployActive = false,
                        deployStepNotes = steps + "✗ $err",
                        deployResultMsg = err,
                        deployIsError = true,
                        logs = bridge.getLogs(),
                        statusToast = err
                    )
                }
                return@launch
            }
            steps.add("✓ 2/4 ติดตั้ง ${apk.name} สำเร็จ")

            // Step 3: Set Device Owner + System Permissions
            _ui.update {
                it.copy(
                    deployPercent = 0.72f,
                    deployTitle = "กำลังติดตั้งครบชุดอัตโนมัติ (ขั้นตอน 3/4)",
                    deployDetail = "กำลังตั้งสิทธิ์ Device Owner + Overlay + Usage Stats + Battery Whitelist...",
                    deployStepNotes = steps + "⏳ 3/4 กำลังตั้ง Device Owner และสิทธิ์ระบบ...",
                    statusToast = "3/4 กำลังตั้ง Device Owner + สิทธิ์..."
                )
            }
            val ownerRes = bridge.setupDeviceOwnerAndPermissions(ip)
            val ownerOut = ownerRes.output()
            val ownerOk = ownerRes.ok() ||
                ownerOut.contains("Active admin set", ignoreCase = true) ||
                ownerOut.contains("already", ignoreCase = true)
            steps.add(
                if (ownerOk) {
                    "✓ 3/4 ตั้ง Device Owner + Overlay + Usage Stats + Battery Whitelist สำเร็จ"
                } else {
                    "⚠ 3/4 ตั้งสิทธิ์เพิ่มเติมเสร็จ (Device Owner อาจถูกตั้งไว้อยู่แล้ว — ดู Telemetry)"
                }
            )

            // Step 4: Launch JaecooMedia & Wait for HTTP :8088
            _ui.update {
                it.copy(
                    deployPercent = 0.90f,
                    deployTitle = "กำลังติดตั้งครบชุดอัตโนมัติ (ขั้นตอน 4/4)",
                    deployDetail = "กำลังเปิดแอป JaecooMedia บนจอรถและรอพอร์ต :8088 พร้อมใช้งาน...",
                    deployStepNotes = steps + "⏳ 4/4 กำลังเปิด JaecooMedia บนจอรถ...",
                    statusToast = "4/4 กำลังเปิด JaecooMedia บนจอรถ..."
                )
            }
            bridge.runShellCommand(ip, "am start -n com.jaecoo.media/.MainActivity")
            var httpReady = false
            for (attempt in 1..8) {
                delay(1_000L)
                if (bridge.probeHost(ip)?.httpOpen() == true) {
                    httpReady = true
                    break
                }
            }
            steps.add(
                if (httpReady) "✓ 4/4 เปิดแอป JaecooMedia และเชื่อม HTTP :8088 สำเร็จ"
                else "⚠ 4/4 สั่งเปิด JaecooMedia แล้ว (รอแอปบูตสักครู่)"
            )

            val doneMsg = if (httpReady) {
                "ติดตั้งครบชุดอัตโนมัติเสร็จสมบูรณ์! (${apk.name} + Device Owner + เปิดใช้งานบนรถแล้ว)"
            } else {
                "ติดตั้งและเปิด JaecooMedia เสร็จแล้ว — กรุณารอสักครู่หรือกด เชื่อมต่อ อีกครั้ง"
            }

            _ui.update {
                it.copy(
                    isBusy = false,
                    deployActive = false,
                    deployPercent = 1f,
                    deployStepNotes = steps,
                    deployResultMsg = doneMsg,
                    deployIsError = false,
                    logs = bridge.getLogs(),
                    statusToast = doneMsg
                )
            }
            connectBothChannels()
        }
    }

    fun runShell(command: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty() || command.isBlank()) return
        scope.launch {
            _ui.update { it.copy(isBusy = true) }
            val res = bridge.runShellCommand(ip, command.trim())
            _ui.update {
                it.copy(
                    isBusy = false,
                    logs = bridge.getLogs(),
                    statusToast = if (res.ok()) "รันคำสั่งสำเร็จ" else "คำสั่งล้มเหลว (${res.exitCode()})"
                )
            }
        }
    }

    fun openCarWifiSettings() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update { it.copy(isBusy = true, statusToast = "กำลังเปิดหน้าเลือก Wi-Fi บนจอรถ...") }
            var ok = false
            var errMsg = ""

            if (_ui.value.adbOnline || bridge.probeHost(ip)?.adbOpen() == true) {
                val res = bridge.runShellCommand(ip, "am start -a android.settings.WIFI_SETTINGS")
                ok = res.ok() && !res.output().contains("Error", ignoreCase = true)
                if (!ok) errMsg = res.output()
            }
            if (!ok && _ui.value.httpOnline) {
                val res = bridge.proxyToCarHttp(ip, "POST", "/api/system/wifi-settings", "application/json", "{}".toByteArray())
                val j = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
                ok = res.statusCode() == 200 && j?.optBoolean("ok", false) == true
                if (!ok) errMsg = j?.optString("error").orEmpty().ifBlank { "HTTP ${res.statusCode()}" }
            }

            _ui.update {
                it.copy(
                    isBusy = false,
                    logs = bridge.getLogs(),
                    statusToast = if (ok) {
                        "เปิดหน้าเลือก Wi-Fi บนจอรถแล้ว"
                    } else {
                        "เปิดหน้าเลือก Wi-Fi ไม่สำเร็จ: ${errMsg.ifBlank { "ตรวจสอบการเชื่อมต่อรถ" }}"
                    }
                )
            }
        }
    }

    fun openCarSystemSettings() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update { it.copy(isBusy = true, statusToast = "กำลังเปิดหน้า System บนจอรถ...") }
            var ok = false
            var errMsg = ""

            if (_ui.value.adbOnline || bridge.probeHost(ip)?.adbOpen() == true) {
                val res = bridge.runShellCommand(
                    ip,
                    "am start -n com.android.settings/.Settings\\\$SystemDashboardActivity || am start -a android.settings.SYSTEM_SETTINGS || am start -a android.settings.SETTINGS"
                )
                ok = res.ok() && (!res.output().contains("Error", ignoreCase = true) || res.output().contains("Starting:", ignoreCase = true))
                if (!ok) errMsg = res.output()
            }
            if (!ok && _ui.value.httpOnline) {
                val res = bridge.proxyToCarHttp(ip, "POST", "/api/system/system-settings", "application/json", "{}".toByteArray())
                val j = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
                ok = res.statusCode() == 200 && j?.optBoolean("ok", false) == true
                if (!ok) errMsg = j?.optString("error").orEmpty().ifBlank { "HTTP ${res.statusCode()}" }
            }

            _ui.update {
                it.copy(
                    isBusy = false,
                    logs = bridge.getLogs(),
                    statusToast = if (ok) {
                        "เปิดหน้า System บนจอรถแล้ว"
                    } else {
                        "เปิดหน้า System ไม่สำเร็จ: ${errMsg.ifBlank { "ตรวจสอบการเชื่อมต่อรถ" }}"
                    }
                )
            }
        }
    }

    fun rebootHeadUnit() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == StudioLang.EN
        if (ip.isEmpty()) return toast(if (isEn) "Please enter car IP first" else "กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    statusToast = if (isEn) "Sending reboot command to head unit..." else "กำลังส่งคำสั่งรีสตาร์ทจอรถ..."
                )
            }
            var ok = false
            var errMsg = ""

            if (_ui.value.adbOnline || bridge.probeHost(ip)?.adbOpen() == true) {
                val res = bridge.runShellCommand(ip, "svc power reboot || reboot")
                ok = res.ok() && !res.output().contains("Error", ignoreCase = true)
                if (!ok) errMsg = res.output()
            }
            if (!ok && _ui.value.httpOnline) {
                val res = bridge.proxyToCarHttp(ip, "POST", "/api/ota/reboot", "application/json", "{}".toByteArray())
                val j = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
                ok = res.statusCode() == 200
                if (!ok) errMsg = j?.optString("error").orEmpty().ifBlank { "HTTP ${res.statusCode()}" }
            }

            _ui.update {
                it.copy(
                    isBusy = false,
                    logs = bridge.getLogs(),
                    statusToast = if (ok) {
                        if (isEn) "Reboot command sent! Wait for head unit to restart." else "ส่งคำสั่งรีสตาร์ทจอรถแล้ว กรุณารอหน้าจอบูตใหม่"
                    } else {
                        if (isEn) "Reboot failed: ${errMsg.ifBlank { "Check connection" }}" else "สั่งรีสตาร์ทจอรถไม่สำเร็จ: ${errMsg.ifBlank { "ตรวจสอบการเชื่อมต่อรถ" }}"
                    }
                )
            }
        }
    }

    // --- Service Center HTTP API ---

    private fun parseAndOrderSvcApps(json: JSONObject): List<SvcAppItem> {
        val arr = json.optJSONArray("userApps") ?: JSONArray()
        val parsed = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("packageName")
                if (pkg.isBlank()) continue
                val isCore = o.optBoolean("isCoreApp", false) ||
                    pkg == "com.jaecoo.media" ||
                    pkg == "com.rosan.dhizuku"
                add(
                    SvcAppItem(
                        packageName = pkg,
                        label = o.optString("label").ifBlank { pkg },
                        isHidden = o.optBoolean("isHidden", false),
                        sizeMb = o.optDouble("sizeMb", 0.0),
                        isCoreApp = isCore
                    )
                )
            }
        }.toMutableList()

        // Ensure JaecooMedia appears even if connected to an older v3.6.8 head-unit build
        if (parsed.none { it.packageName == "com.jaecoo.media" }) {
            parsed.add(
                0,
                SvcAppItem(
                    packageName = "com.jaecoo.media",
                    label = "JaecooMedia",
                    isHidden = false,
                    sizeMb = 0.0,
                    isCoreApp = true
                )
            )
        }

        return parsed.sortedWith(
            compareBy<SvcAppItem> {
                when (it.packageName) {
                    "com.jaecoo.media" -> 0
                    "com.rosan.dhizuku" -> 1
                    else -> 2
                }
            }.thenBy { it.label.lowercase(Locale.ROOT) }
        )
    }

    fun refreshServiceStatus() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            val res = bridge.proxyToCarHttp(ip, "GET", "/api/service/status", null, null)
            if (res.statusCode() != 200) return@launch
            runCatching {
                val json = JSONObject(String(res.body(), Charsets.UTF_8))
                if (!json.optBoolean("ok", false)) return@launch

                val apps = parseAndOrderSvcApps(json)
                val curPkgs = apps.map { it.packageName }.toSet()
                val prevSel = _ui.value.svcSelectedPkgs
                val prevKnown = _ui.value.svcKnownPkgs
                val nextSelected = buildSet {
                    prevSel.forEach { if (it in curPkgs) add(it) }
                    apps.forEach { if (it.packageName !in prevKnown) add(it.packageName) }
                }

                val isBusy = json.optBoolean("isBusy", false)
                _ui.update {
                    it.copy(
                        httpOnline = true,
                        isDirectOwner = json.optBoolean("isDirectOwner", it.isDirectOwner),
                        svcBusy = isBusy,
                        svcProgressText = json.optString("progressText").takeIf { s -> s.isNotBlank() },
                        svcStatusMsg = json.optString("statusMessage").takeIf { s -> s.isNotBlank() },
                        svcErrorMsg = json.optString("errorMessage").takeIf { s -> s.isNotBlank() },
                        svcLatestBackupName = json.optString("latestBackupName"),
                        svcLatestBackupSizeBytes = json.optLong("latestBackupSizeBytes", 0L),
                        svcLatestBackupCount = json.optInt("latestBackupAppCount", 0),
                        svcApps = apps,
                        svcSelectedPkgs = nextSelected,
                        svcKnownPkgs = curPkgs
                    )
                }

                if (isBusy) {
                    svcPollJob?.cancel()
                    svcPollJob = scope.launch {
                        delay(1_200L)
                        refreshServiceStatus()
                    }
                }
            }
        }
    }

    fun toggleSvcPackage(pkg: String) {
        _ui.update { st ->
            val next = if (pkg in st.svcSelectedPkgs) st.svcSelectedPkgs - pkg else st.svcSelectedPkgs + pkg
            st.copy(svcSelectedPkgs = next)
        }
    }

    fun selectAllSvc(selectAll: Boolean) {
        _ui.update { st ->
            st.copy(svcSelectedPkgs = if (selectAll) st.svcApps.map { it.packageName }.toSet() else emptySet())
        }
    }

    fun setSvcAutoBackup(enabled: Boolean) {
        _ui.update { it.copy(svcAutoBackup = enabled) }
    }

    fun triggerServiceBackup() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        val pkgs = JSONArray(_ui.value.svcSelectedPkgs.toList())
        val body = JSONObject().put("packages", pkgs).toString()
        scope.launch {
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/service/backup", "application/json", body.toByteArray())
            val ok = runCatching { JSONObject(String(res.body())).optBoolean("ok", false) }.getOrDefault(false)
            toast(if (ok) "เริ่มสำรองข้อมูล ${pkgs.length()} แอป บนรถแล้ว..." else "เริ่มสำรองข้อมูลไม่สำเร็จ")
            refreshServiceStatus()
        }
    }

    fun cleanForService(mode: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        val pkgs = _ui.value.svcSelectedPkgs.toList()
        if (pkgs.isEmpty()) return toast("กรุณาเลือกแอปอย่างน้อย 1 แอป")
        val body = JSONObject()
            .put("mode", mode)
            .put("autoBackup", _ui.value.svcAutoBackup)
            .put("packages", JSONArray(pkgs))
            .toString()
        scope.launch {
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/service/clean", "application/json", body.toByteArray())
            val ok = runCatching { JSONObject(String(res.body())).optBoolean("ok", false) }.getOrDefault(false)
            toast(if (ok) "กำลังเตรียมรถเข้าศูนย์..." else "ดำเนินการไม่สำเร็จ")
            refreshServiceStatus()
        }
    }

    fun restoreHiddenApps() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            bridge.proxyToCarHttp(ip, "POST", "/api/service/restore/hidden", "application/json", "{}".toByteArray())
            toast("กำลังเปิดแสดงแอปที่ซ่อน...")
            refreshServiceStatus()
        }
    }

    fun restoreLocalBackup() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            bridge.proxyToCarHttp(ip, "POST", "/api/service/restore/local", "application/json", "{}".toByteArray())
            toast("กำลังกู้คืนจากไฟล์สำรองล่าสุดบนรถ...")
            refreshServiceStatus()
        }
    }

    fun forceStopCarApp(app: SvcAppItem) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (app.packageName == "com.jaecoo.media") {
            return toast("ไม่สามารถบังคับปิด JaecooMedia ขณะเชื่อมต่ออยู่ได้")
        }
        scope.launch {
            _ui.update { it.copy(svcBusy = true, svcProgressText = "กำลังบังคับหยุดแอป ${app.label}...", svcErrorMsg = null) }
            val hasAdb = _ui.value.adbOnline || bridge.probeHost(ip)?.adbOpen() == true
            var ok = false
            var errMsg = ""

            if (hasAdb) {
                val res = bridge.runShellCommand(ip, "am force-stop ${app.packageName}")
                ok = res.ok()
                if (!ok) errMsg = res.output()
            }
            if (!ok && _ui.value.httpOnline) {
                val body = JSONObject().put("packageName", app.packageName).toString()
                val res = bridge.proxyToCarHttp(ip, "POST", "/api/service/app/stop", "application/json", body.toByteArray())
                val j = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
                ok = res.statusCode() == 200 && j?.optBoolean("ok", false) == true
                if (!ok) errMsg = j?.optString("error").orEmpty().ifBlank { "HTTP ${res.statusCode()}" }
            }

            bridge.log("APP", if (ok) "Force Quit OK: ${app.label} (${app.packageName})" else "Force Quit failed: ${app.packageName} -> $errMsg")
            val msg = if (ok) "บังคับหยุดแอป ${app.label} เรียบร้อยแล้ว" else null
            val err = if (!ok) "บังคับหยุด ${app.label} ไม่สำเร็จ: ${errMsg.ifBlank { "ไม่ทราบสาเหตุ" }}" else null
            _ui.update {
                it.copy(
                    svcBusy = false,
                    svcProgressText = null,
                    svcStatusMsg = msg,
                    svcErrorMsg = err,
                    logs = bridge.getLogs(),
                    statusToast = msg ?: err
                )
            }
        }
    }

    fun uninstallSingleCarApp(app: SvcAppItem) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (app.packageName == "com.jaecoo.media") {
            return toast("JaecooMedia ใช้ปุ่ม 'คืนรถเดิม 100%' เพื่อล้างสิทธิ์และถอนการติดตั้งครับ")
        }
        scope.launch {
            _ui.update { it.copy(svcBusy = true, svcProgressText = "กำลังตรวจสอบและถอนการติดตั้ง ${app.label}...", svcErrorMsg = null) }
            val probe = bridge.probeHost(ip)
            val adbReady = (probe?.adbOpen() == true) && run {
                bridge.connectWifiAdb(ip)
                bridge.getAdbDeviceState(AdbBridge.normalizeTarget(ip)) == "device"
            }

            var ok = false
            var errMsg = ""

            if (adbReady) {
                val sysPkgs = bridge.listPackagesByFlag(ip, "-s").toSet()
                val isBlocked = sysPkgs.contains(app.packageName) ||
                    AdbBridge.isReservedCarOrSystemPackage(app.packageName) ||
                    !bridge.isUserDataPackagePath(ip, app.packageName)
                if (isBlocked) {
                    errMsg = "ไม่อนุญาตให้ลบแอประบบหรือแอปที่ติดมากับตัวรถ (${app.packageName})"
                } else {
                    val res = bridge.uninstallPackage(ip, app.packageName)
                    ok = res.ok() && res.output().contains("Success", ignoreCase = true)
                    if (!ok) errMsg = res.output()
                }
            } else if (_ui.value.httpOnline) {
                val body = JSONObject().put("packageName", app.packageName).toString()
                val res = bridge.proxyToCarHttp(ip, "POST", "/api/service/app/uninstall", "application/json", body.toByteArray())
                val j = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
                ok = res.statusCode() == 200 && j?.optBoolean("ok", false) == true
                if (!ok) errMsg = j?.optString("error").orEmpty().ifBlank { "HTTP ${res.statusCode()}" }
            } else {
                errMsg = "ยังไม่ได้เชื่อมต่อ ADB (:5555) หรือ HTTP (:8088)"
            }

            bridge.log("APP", if (ok) "Uninstall OK: ${app.label} (${app.packageName})" else "Uninstall failed: ${app.packageName} -> $errMsg")
            if (ok && _ui.value.httpOnline) {
                refreshServiceAppListOnly(ip)
            }
            val msg = if (ok) "ถอนการติดตั้ง ${app.label} ออกจากรถเรียบร้อยแล้ว" else null
            val err = if (!ok) "ถอนการติดตั้ง ${app.label} ไม่สำเร็จ: ${errMsg.ifBlank { "ไม่ทราบสาเหตุ" }}" else null
            _ui.update {
                it.copy(
                    svcBusy = false,
                    svcProgressText = null,
                    svcStatusMsg = msg,
                    svcErrorMsg = err,
                    logs = bridge.getLogs(),
                    statusToast = msg ?: err
                )
            }
        }
    }

    fun factoryResetCarToStock(saveZipDir: File?) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        val selectedPkgs = _ui.value.svcSelectedPkgs.toSet()
        val autoBackup = _ui.value.svcAutoBackup

        scope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    svcBusy = true,
                    svcErrorMsg = null,
                    svcStatusMsg = null,
                    svcProgressText = "กำลังตรวจสอบการเชื่อมต่อรถก่อนคืนค่าเดิม..."
                )
            }

            val probe0 = bridge.probeHost(ip)
            var httpOnline = probe0?.httpOpen() == true
            val adbTarget = AdbBridge.normalizeTarget(ip)
            if (probe0?.adbOpen() == true && bridge.isAdbAvailable()) {
                bridge.connectWifiAdb(ip)
            }
            var adbDeviceReady = probe0?.adbOpen() == true &&
                bridge.getAdbDeviceState(adbTarget) == "device"

            if (!httpOnline && !adbDeviceReady) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        svcBusy = false,
                        svcProgressText = null,
                        svcErrorMsg = "ไม่สามารถเชื่อมต่อรถได้ กรุณาเช็ก Wi-Fi / ADB (:5555) หรือ HTTP (:8088) แล้วลองใหม่",
                        logs = bridge.getLogs()
                    )
                }
                return@launch
            }

            var savedPath = ""

            // 1) Back up & download .zip to computer BEFORE deleting anything
            if (httpOnline && autoBackup) {
                _ui.update { it.copy(svcProgressText = "1/5 กำลังสำรองไฟล์ .zip บนรถ...") }
                val body = JSONObject().put("packages", JSONArray(selectedPkgs.toList())).toString()
                val bkRes = bridge.proxyToCarHttp(ip, "POST", "/api/service/backup", "application/json", body.toByteArray())
                val bkOk = bkRes.statusCode() == 200 &&
                    runCatching { JSONObject(String(bkRes.body(), Charsets.UTF_8)).optBoolean("ok", false) }.getOrDefault(false)
                if (!bkOk) {
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            svcBusy = false,
                            svcProgressText = null,
                            svcErrorMsg = "สำรองข้อมูลบนรถไม่สำเร็จ — ยกเลิกการล้างรถเพื่อความปลอดภัย",
                            logs = bridge.getLogs()
                        )
                    }
                    return@launch
                }
                delay(700L)
                waitUntilCarServiceIdle(ip, maxWaitSeconds = 180)

                if (saveZipDir != null) {
                    _ui.update { it.copy(svcProgressText = "2/5 กำลังดาวน์โหลดไฟล์ .zip มาเก็บในคอมพ์...") }
                    val dlRes = runCatching {
                        bridge.downloadLatestBackupTo(ip, saveZipDir) { pct, got, total, speed ->
                            val gotMb = String.format(Locale.US, "%.1f", got / (1024.0 * 1024.0))
                            val totMb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                            val sp = String.format(Locale.US, "%.1f", speed)
                            _ui.update {
                                it.copy(
                                    transferPercent = pct,
                                    transferText = "กำลังโหลด .zip ลงคอมพ์ • $pct% ($gotMb / $totMb MB • $sp MB/s)"
                                )
                            }
                        }
                    }
                    _ui.update { it.copy(transferPercent = null, transferText = null) }
                    val dlFile = dlRes.getOrNull()
                    if (dlRes.isFailure || dlFile == null || !dlFile.exists() || dlFile.length() == 0L) {
                        _ui.update {
                            it.copy(
                                isBusy = false,
                                svcBusy = false,
                                svcProgressText = null,
                                svcErrorMsg = "ดาวน์โหลดไฟล์ .zip ลงคอมพ์ไม่สำเร็จ (${dlRes.exceptionOrNull()?.message ?: "unknown"}) — ยกเลิกการล้างรถเพื่อความปลอดภัย",
                                logs = bridge.getLogs()
                            )
                        }
                        return@launch
                    }
                    savedPath = dlFile.absolutePath
                }
            }

            // 2) Run in-app factory reset (if old version lacks apiRevision >= 2 or returns 404 & ADB ready -> auto-upgrade JaecooMedia first!)
            if (httpOnline) {
                val stPre = bridge.proxyToCarHttp(ip, "GET", "/api/service/status", null, null)
                val apiRev = runCatching {
                    JSONObject(String(stPre.body(), Charsets.UTF_8)).optInt("apiRevision", 1)
                }.getOrDefault(1)

                _ui.update { it.copy(svcProgressText = "3/5 กำลังเปิดแสดงแอประบบเดิม ล้างสิทธิ์ Device Owner และลบแอปเสริม...") }
                val resetBody = JSONObject()
                    .put("autoBackup", false)
                    .put("promptSelfDelete", !adbDeviceReady)
                    .put("packages", JSONArray(selectedPkgs.toList()))
                    .toString()

                var resetRes = if (apiRev < 2 && adbDeviceReady) {
                    AdbBridge.HttpProxyResult(404, "application/json", "{}".toByteArray())
                } else {
                    bridge.proxyToCarHttp(ip, "POST", "/api/service/factory-reset", "application/json", resetBody.toByteArray())
                }

                if (resetRes.statusCode() == 404 && adbDeviceReady) {
                    val mediaApk = bridge.resolveBundledApkFile("media")
                    if (mediaApk != null && mediaApk.exists()) {
                        _ui.update { it.copy(svcProgressText = "3/5 กำลังอัปเดตตัวช่วยปลดสิทธิ์ (${mediaApk.name})...") }
                        bridge.log("RESET", "Updating JaecooMedia on car (apiRev=$apiRev) before clearing Device Owner")
                        val upg = bridge.installApk(ip, mediaApk)
                        if (upg.ok()) {
                            bridge.runShellCommand(ip, "am start -n com.jaecoo.media/.MainActivity")
                            var httpBack = false
                            for (attempt in 1..15) {
                                delay(1_000L)
                                if (bridge.probeHost(ip)?.httpOpen() == true) {
                                    httpBack = true
                                    break
                                }
                            }
                            if (httpBack) {
                                resetRes = bridge.proxyToCarHttp(ip, "POST", "/api/service/factory-reset", "application/json", resetBody.toByteArray())
                            }
                        }
                    }
                }

                if (resetRes.statusCode() == 200) {
                    val resetJson = runCatching { JSONObject(String(resetRes.body(), Charsets.UTF_8)) }.getOrNull()
                    bridge.log("RESET", "HTTP /api/service/factory-reset -> ${resetJson?.toString() ?: "200"}")
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 120)
                    val postSt = bridge.proxyToCarHttp(ip, "GET", "/api/service/status", null, null)
                    if (postSt.statusCode() == 200) {
                        val stJson = runCatching { JSONObject(String(postSt.body(), Charsets.UTF_8)) }.getOrNull()
                        val err = stJson?.optString("errorMessage").orEmpty()
                        val okMsg = stJson?.optString("statusMessage").orEmpty()
                        val stillOwner = stJson?.optBoolean("isDirectOwner", false) ?: false
                        if (err.isNotBlank()) bridge.log("RESET", "Car error: $err")
                        if (okMsg.isNotBlank()) bridge.log("RESET", "Car status: $okMsg")
                        bridge.log("RESET", "Car isDirectOwner after clear=$stillOwner")
                    }
                } else {
                    bridge.log("RESET", "HTTP /api/service/factory-reset status=${resetRes.statusCode()}")
                    // Fallback: at least unhide hidden apps via legacy endpoint if still on older version
                    bridge.proxyToCarHttp(ip, "POST", "/api/service/restore/hidden", "application/json", "{}".toByteArray())
                    delay(1_200L)
                }
            }

            // 3) Over Wi-Fi ADB: strictly verify system vs /data/app packages so OEM car apps are NEVER touched,
            //    then finish removing any remaining user apps, Dhizuku, and JaecooMedia.
            val removedPkgs = mutableListOf<String>()
            val failedPkgs = mutableListOf<String>()
            var dhizukuRemoved = false
            var jaecooRemoved = false

            if (adbDeviceReady || bridge.probeHost(ip)?.adbOpen() == true) {
                bridge.connectWifiAdb(ip)
                if (bridge.getAdbDeviceState(adbTarget) == "device") {
                    adbDeviceReady = true
                    _ui.update { it.copy(svcProgressText = "4/5 กำลังตรวจสอบรายชื่อแอประบบเดิมและลบเฉพาะแอปเสริม...") }

                    val disabled = bridge.listPackagesByFlag(ip, "-d")
                    disabled.forEach { pkg ->
                        if (pkg != "com.jaecoo.media" && pkg != "com.rosan.dhizuku") {
                            bridge.enablePackage(ip, pkg)
                        }
                    }

                    val systemPkgs = bridge.listPackagesByFlag(ip, "-s").toSet()
                    val thirdParty = bridge.listPackagesByFlag(ip, "-3").toSet()

                    val safeUserTargets = thirdParty.filter { pkg ->
                        pkg != "com.jaecoo.media" &&
                            pkg != "com.rosan.dhizuku" &&
                            !systemPkgs.contains(pkg) &&
                            !AdbBridge.isReservedCarOrSystemPackage(pkg) &&
                            bridge.isUserDataPackagePath(ip, pkg) &&
                            (selectedPkgs.isEmpty() || pkg in selectedPkgs)
                    }.sorted()

                    bridge.log("RESET", "Verified ${safeUserTargets.size} third-party user apps to remove (system/stock protected: ${systemPkgs.size})")

                    safeUserTargets.forEachIndexed { idx, pkg ->
                        _ui.update { it.copy(svcProgressText = "4/5 กำลังลบแอปเสริม (${idx + 1}/${safeUserTargets.size}): $pkg...") }
                        val res = bridge.uninstallPackage(ip, pkg)
                        if (res.ok() && res.output().contains("Success", ignoreCase = true)) {
                            removedPkgs.add(pkg)
                        } else {
                            failedPkgs.add(pkg)
                        }
                    }

                    if ("com.rosan.dhizuku" in thirdParty &&
                        !systemPkgs.contains("com.rosan.dhizuku") &&
                        bridge.isUserDataPackagePath(ip, "com.rosan.dhizuku")
                    ) {
                        _ui.update { it.copy(svcProgressText = "5/5 กำลังลบ Dhizuku...") }
                        val dRes = bridge.uninstallPackage(ip, "com.rosan.dhizuku")
                        dhizukuRemoved = dRes.ok() && dRes.output().contains("Success", ignoreCase = true)
                        if (!dhizukuRemoved) failedPkgs.add("com.rosan.dhizuku")
                    } else {
                        dhizukuRemoved = "com.rosan.dhizuku" !in thirdParty
                    }

                    if ("com.jaecoo.media" in thirdParty &&
                        bridge.isUserDataPackagePath(ip, "com.jaecoo.media")
                    ) {
                        _ui.update { it.copy(svcProgressText = "5/5 กำลังลบ JaecooMedia ออกจากจอรถ...") }
                        delay(800L)
                        var jRes = bridge.uninstallPackage(ip, "com.jaecoo.media")
                        if (!(jRes.ok() && jRes.output().contains("Success", ignoreCase = true))) {
                            delay(1_500L)
                            jRes = bridge.uninstallPackage(ip, "com.jaecoo.media")
                        }
                        jaecooRemoved = jRes.ok() && jRes.output().contains("Success", ignoreCase = true)
                        if (!jaecooRemoved) failedPkgs.add("com.jaecoo.media")
                    } else {
                        jaecooRemoved = "com.jaecoo.media" !in thirdParty
                    }

                    bridge.runShellCommand(ip, "input keyevent 3")
                }
            }

            var sysModCleaned = false
            if (adbDeviceReady && _ui.value.svcCleanSystemMod) {
                val cap = bridge.checkSystemModCapability(ip)
                if (cap.modInstalled()) {
                    _ui.update { it.copy(svcProgressText = "5/5 กำลังถอน System WebView / microG ออกจาก /system...") }
                    val sysRes = bridge.restoreSystemGoogleMapsSuite(ip, false)
                    sysModCleaned = sysRes.ok()
                    if (!sysRes.ok()) failedPkgs.add("system-mod: ${sysRes.message()}")
                }
            }

            // 4) Refresh telemetry without overwriting our accurate status message with old car backup status
            val afterProbe = bridge.probeHost(ip)
            val afterHttp = afterProbe?.httpOpen() == true
            val tel = if (afterProbe != null && bridge.isAdbAvailable()) bridge.fetchDeviceTelemetry(ip) else emptyMap()
            val afterAdbOk = tel["adbState"] == "device"
            val ownerRaw = tel["deviceOwner"].orEmpty()

            val doneMsg = if (failedPkgs.isEmpty() && (!afterHttp || jaecooRemoved)) {
                buildString {
                    append("คืนรถเดิม 100% เรียบร้อยแล้ว!")
                    if (removedPkgs.isNotEmpty()) append(" • ลบแอปเสริม ${removedPkgs.size} แอป")
                    if (dhizukuRemoved) append(" • ลบ Dhizuku")
                    if (jaecooRemoved) append(" • ลบ JaecooMedia")
                    if (sysModCleaned) append(" • ล้าง /system (WebView/microG)")
                    if (savedPath.isNotBlank()) append(" • เก็บ .zip ไว้ที่ $savedPath")
                }
            } else null

            val errMsg = if (doneMsg == null) {
                buildString {
                    append("ดำเนินการยังไม่สมบูรณ์: ")
                    if (failedPkgs.isNotEmpty()) {
                        append("ลบไม่สำเร็จ (${failedPkgs.joinToString(", ")})")
                    } else {
                        append("JaecooMedia ยังทำงานอยู่บนรถ (:8088)")
                    }
                    if (!adbDeviceReady) {
                        append(" — กรุณาเช็กการเชื่อม ADB :5555 แล้วลองใหม่")
                    } else if (ownerRaw.isNotBlank()) {
                        append(" — Device Owner ยังค้างอยู่ที่ $ownerRaw")
                    }
                }
            } else null

            _ui.update {
                it.copy(
                    isBusy = false,
                    svcBusy = false,
                    svcProgressText = null,
                    svcStatusMsg = doneMsg,
                    svcErrorMsg = errMsg,
                    adbOnline = afterAdbOk,
                    httpOnline = afterHttp,
                    isConnected = afterAdbOk || afterHttp,
                    jaecooVersion = if (afterHttp) tel["jaecooVersion"].orEmpty() else "",
                    isDirectOwner = ownerRaw.contains("com.jaecoo.media"),
                    svcApps = if (!afterHttp) emptyList() else it.svcApps,
                    svcSelectedPkgs = if (!afterHttp) emptySet() else it.svcSelectedPkgs,
                    svcKnownPkgs = if (!afterHttp) emptySet() else it.svcKnownPkgs,
                    logs = bridge.getLogs(),
                    statusToast = doneMsg ?: errMsg
                )
            }
            if (afterHttp) {
                // Reload app list so UI accurately reflects any remaining apps
                refreshServiceAppListOnly(ip)
            }
        }
    }

    private suspend fun refreshServiceAppListOnly(ip: String) {
        val res = bridge.proxyToCarHttp(ip, "GET", "/api/service/status", null, null)
        if (res.statusCode() != 200) return
        runCatching {
            val json = JSONObject(String(res.body(), Charsets.UTF_8))
            if (!json.optBoolean("ok", false)) return
            val apps = parseAndOrderSvcApps(json)
            val curPkgs = apps.map { it.packageName }.toSet()
            _ui.update {
                it.copy(
                    isDirectOwner = json.optBoolean("isDirectOwner", it.isDirectOwner),
                    svcApps = apps,
                    svcSelectedPkgs = curPkgs,
                    svcKnownPkgs = curPkgs
                )
            }
        }
    }

    fun fullRestoreFromZipAfterService(zipFile: File) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (!zipFile.exists()) return toast("ไม่พบไฟล์ ${zipFile.name}")
        scope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    svcBusy = true,
                    svcErrorMsg = null,
                    svcStatusMsg = null,
                    svcProgressText = "1/4 กำลังตรวจสอบการติดตั้ง JaecooMedia บนรถ..."
                )
            }

            var httpReady = bridge.probeHost(ip)?.httpOpen() == true
            if (!httpReady) {
                val mediaApk = bridge.resolveBundledApkFile("media")
                if (mediaApk == null || !mediaApk.exists()) {
                    _ui.update { it.copy(isBusy = false, svcBusy = false, svcProgressText = null, statusToast = "ไม่พบไฟล์ JaecooMedia.apk ในชุดโปรแกรม") }
                    return@launch
                }
                _ui.update { it.copy(svcProgressText = "2/4 กำลังติดตั้ง ${mediaApk.name} ลงรถ...") }
                val ins = bridge.installApk(ip, mediaApk)
                if (!ins.ok()) {
                    _ui.update { it.copy(isBusy = false, svcBusy = false, svcProgressText = null, svcErrorMsg = "ติดตั้ง JaecooMedia ไม่สำเร็จ: ${ins.output()}", logs = bridge.getLogs()) }
                    return@launch
                }
                _ui.update { it.copy(svcProgressText = "3/4 กำลังตั้ง Device Owner และสิทธิ์ระบบ...") }
                bridge.setupDeviceOwnerAndPermissions(ip)
                bridge.runShellCommand(ip, "am start -n com.jaecoo.media/.MainActivity")

                for (attempt in 1..15) {
                    delay(1_000L)
                    if (bridge.probeHost(ip)?.httpOpen() == true) {
                        httpReady = true
                        break
                    }
                }
            }

            if (!httpReady) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        svcBusy = false,
                        svcProgressText = null,
                        svcErrorMsg = "เปิดเซิร์ฟเวอร์ JaecooMedia :8088 ไม่สำเร็จ กรุณาเปิดแอป JaecooMedia บนจอรถแล้วลองใหม่",
                        logs = bridge.getLogs()
                    )
                }
                return@launch
            }

            _ui.update { it.copy(isBusy = false, svcBusy = false, svcProgressText = null, httpOnline = true) }
            uploadBackupZip(zipFile)
        }
    }

    private suspend fun waitUntilCarServiceIdle(ip: String, maxWaitSeconds: Int) {
        for (i in 0 until maxWaitSeconds) {
            delay(1_200L)
            val st = bridge.proxyToCarHttp(ip, "GET", "/api/service/status", null, null)
            if (st.statusCode() != 200) break
            val json = runCatching { JSONObject(String(st.body(), Charsets.UTF_8)) }.getOrNull() ?: break
            val pText = json.optString("progressText")
            if (pText.isNotBlank()) {
                _ui.update { it.copy(svcProgressText = pText) }
            }
            if (!json.optBoolean("isBusy", false)) break
        }
    }

    fun downloadLatestBackupToComputer(destDir: File) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            _ui.update { it.copy(transferPercent = 0, transferText = "กำลังดาวน์โหลดไฟล์ .zip ลงคอมพ์...") }
            runCatching {
                bridge.downloadLatestBackupTo(ip, destDir) { pct, got, total, speed ->
                    val gotMb = String.format(Locale.US, "%.1f", got / (1024.0 * 1024.0))
                    val totMb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                    val sp = String.format(Locale.US, "%.1f", speed)
                    _ui.update {
                        it.copy(
                            transferPercent = pct,
                            transferText = "กำลังดาวน์โหลด • $pct% ($gotMb / $totMb MB • $sp MB/s)"
                        )
                    }
                }
            }.onSuccess { outFile ->
                _ui.update {
                    it.copy(
                        transferPercent = null,
                        transferText = null,
                        logs = bridge.getLogs(),
                        statusToast = "บันทึกไฟล์แล้ว: ${outFile.absolutePath}"
                    )
                }
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        transferPercent = null,
                        transferText = null,
                        statusToast = "ดาวน์โหลดไม่สำเร็จ: ${err.message}"
                    )
                }
            }
        }
    }

    fun uploadBackupZip(file: File) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (_ui.value.isUploadingZip || !file.exists()) return
        uploadCancelFlag.set(false)
        scope.launch {
            val totalMb = String.format(Locale.US, "%.1f", file.length() / (1024.0 * 1024.0))
            _ui.update {
                it.copy(
                    isUploadingZip = true,
                    svcErrorMsg = null,
                    svcStatusMsg = null,
                    transferPercent = 0,
                    transferText = "กำลังอัปโหลด ${file.name} • 0% (0.0 / $totalMb MB)"
                )
            }
            val res = bridge.uploadBackupZipStreaming(ip, file, uploadCancelFlag) { pct, sent, total, speed ->
                val sentMb = String.format(Locale.US, "%.1f", sent / (1024.0 * 1024.0))
                val totMb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                val sp = String.format(Locale.US, "%.1f", speed)
                val msg = if (sent >= total) {
                    "อัปโหลดครบ 100% ($totMb MB) • กำลังตรวจสอบไฟล์บนรถ..."
                } else {
                    "กำลังอัปโหลด ${file.name} • $pct% ($sentMb / $totMb MB • $sp MB/s)"
                }
                _ui.update { it.copy(transferPercent = pct, transferText = msg) }
            }
            val bodyStr = String(res.body(), Charsets.UTF_8)
            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
            val ok = res.statusCode() in 200..299 && (json?.optBoolean("ok", false) == true)
            val errMsg = json?.optString("error")?.takeIf { it.isNotBlank() } ?: "อัปโหลดไม่สำเร็จ (${res.statusCode()})"
            _ui.update {
                it.copy(
                    isUploadingZip = false,
                    transferPercent = null,
                    transferText = null,
                    svcErrorMsg = if (ok) null else errMsg,
                    logs = bridge.getLogs(),
                    statusToast = if (ok) "อัปโหลดครบ 100% แล้ว รถกำลังคืนค่า..." else errMsg
                )
            }
            if (ok) refreshServiceStatus()
        }
    }

    fun cancelZipUpload() {
        uploadCancelFlag.set(true)
    }

    fun exportCompanionApkTo(destFile: File) {
        scope.launch {
            val bundled = bridge.resolveBundledApkFile("installer")
            if (bundled == null || !bundled.exists()) {
                toast("ไม่พบไฟล์ JaecooInstaller.apk ในชุดโปรแกรม")
                return@launch
            }
            runCatching { bundled.copyTo(destFile, overwrite = true) }
                .onSuccess { toast("บันทึกแล้วที่: ${destFile.absolutePath}") }
                .onFailure { toast("บันทึกไม่สำเร็จ: ${it.message}") }
        }
    }

    // --- Media Controls ---

    fun refreshMediaState() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            val res = bridge.proxyToCarHttp(ip, "GET", "/api/state", null, null)
            if (res.statusCode() != 200) return@launch
            runCatching {
                val json = JSONObject(String(res.body(), Charsets.UTF_8))
                val media = json.optJSONObject("activeMedia")
                val title = media?.optString("title")?.takeIf { it.isNotBlank() } ?: "ยังไม่ได้เล่นสื่อ"
                val sub = media?.optString("subtitle")?.takeIf { it.isNotBlank() } ?: "เชื่อมต่อ WIFI : 8088 แล้ว"

                val profArr = json.optJSONArray("profiles") ?: JSONArray()
                val profiles = buildList {
                    for (i in 0 until profArr.length()) {
                        val o = profArr.optJSONObject(i) ?: continue
                        add(
                            M3uProfileItem(
                                id = o.optString("id"),
                                name = o.optString("name"),
                                location = o.optString("location"),
                                isLocalFile = o.optBoolean("isLocalFile", false),
                                channelCount = o.optInt("channelCount", 0),
                                updatedAt = o.optLong("updatedAt", 0L)
                            )
                        )
                    }
                }
                _ui.update {
                    it.copy(
                        isConnected = true,
                        nowTitle = title,
                        nowSubtitle = sub,
                        httpOnline = true,
                        m3uProfiles = profiles
                    )
                }
            }
        }
    }

    fun carMediaPost(path: String, jsonBody: JSONObject = JSONObject()) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        scope.launch {
            val res = bridge.proxyToCarHttp(ip, "POST", path, "application/json", jsonBody.toString().toByteArray())
            val err = runCatching { JSONObject(String(res.body())).optString("error") }.getOrNull()
            if (!err.isNullOrBlank()) toast(err)
            refreshMediaState()
        }
    }

    fun pushM3uProfile(name: String, url: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (url.isBlank()) return toast("กรุณาใส่ลิงก์ .m3u")
        scope.launch {
            val body = JSONObject().put("name", name.trim()).put("url", url.trim()).toString()
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/m3u/profile/add", "application/json", body.toByteArray())
            val json = runCatching { JSONObject(String(res.body())) }.getOrNull()
            val ok = json?.optBoolean("ok", false) == true
            toast(if (ok) "เพิ่มโปรไฟล์ M3U สำเร็จ!" else (json?.optString("error")?.ifBlank { null } ?: "เพิ่ม M3U ไม่สำเร็จ"))
            if (ok) refreshMediaState()
        }
    }

    fun importM3uFile(name: String, file: File) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        if (!file.exists()) return toast("ไม่พบไฟล์ ${file.name}")
        scope.launch {
            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: ""
            if (content.isBlank()) return@launch toast("ไฟล์ M3U ว่างเปล่า")
            val finalName = name.trim().ifBlank { file.nameWithoutExtension }
            val body = JSONObject().put("name", finalName).put("content", content).toString()
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/m3u/profile/importText", "application/json", body.toByteArray())
            val json = runCatching { JSONObject(String(res.body())) }.getOrNull()
            val ok = json?.optBoolean("ok", false) == true
            toast(if (ok) "นำเข้าไฟล์ ${file.name} สำเร็จ!" else (json?.optString("error")?.ifBlank { null } ?: "นำเข้าไฟล์ไม่สำเร็จ"))
            if (ok) refreshMediaState()
        }
    }

    fun updateM3uProfile(profileId: String, name: String, location: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return toast("กรุณากรอก IP รถก่อน")
        val cleanName = name.trim()
        val cleanLoc = location.trim()
        if (cleanName.isBlank()) return toast("กรุณากรอกชื่อโปรไฟล์")
        scope.launch {
            toast("กำลังบันทึกการแก้ไขโปรไฟล์ M3U...")
            val body = JSONObject()
                .put("profileId", profileId)
                .put("name", cleanName)
                .put("location", cleanLoc)
                .toString()
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/m3u/profile/update", "application/json", body.toByteArray())
            val json = runCatching { JSONObject(String(res.body(), Charsets.UTF_8)) }.getOrNull()
            val ok = res.statusCode() == 200 && json?.optBoolean("ok", false) == true
            toast(
                if (ok) "บันทึกการแก้ไขโปรไฟล์ M3U สำเร็จ!"
                else (json?.optString("error")?.ifBlank { null } ?: "แก้ไขโปรไฟล์ไม่สำเร็จ")
            )
            refreshMediaState()
        }
    }

    fun refreshM3uProfile(profileId: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            toast("กำลังรีเฟรชรายการช่อง...")
            val body = JSONObject().put("profileId", profileId).toString()
            val res = bridge.proxyToCarHttp(ip, "POST", "/api/m3u/profile/refresh", "application/json", body.toByteArray())
            val json = runCatching { JSONObject(String(res.body())) }.getOrNull()
            val ok = json?.optBoolean("ok", false) == true
            toast(if (ok) "อัปเดตโปรไฟล์ M3U แล้ว!" else (json?.optString("error")?.ifBlank { null } ?: "อัปเดตไม่สำเร็จ"))
            refreshMediaState()
        }
    }

    fun deleteM3uProfile(profileId: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            val body = JSONObject().put("profileId", profileId).toString()
            bridge.proxyToCarHttp(ip, "POST", "/api/m3u/profile/delete", "application/json", body.toByteArray())
            toast("ลบโปรไฟล์ M3U แล้ว")
            refreshMediaState()
        }
    }

    // --- System-Mod Google Maps (/system) Actions ---

    fun setSysWebViewPath(path: String) = _ui.update { it.copy(sysWebViewPath = path) }
    fun setSysMicroGCorePath(path: String) = _ui.update { it.copy(sysMicroGCorePath = path) }
    fun setSysMicroGProxyPath(path: String) = _ui.update { it.copy(sysMicroGProxyPath = path) }
    fun setSysGmapsPath(path: String) = _ui.update { it.copy(sysGmapsPath = path) }
    fun setSysRebootAfter(v: Boolean) = _ui.update { it.copy(sysRebootAfter = v) }
    fun setSvcCleanSystemMod(v: Boolean) = _ui.update { it.copy(svcCleanSystemMod = v) }

    fun checkSystemModCapability() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = null, sysModIsError = false) }
            val st = bridge.checkSystemModCapability(ip)
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = st,
                    sysModMsg = st.summary(),
                    sysModIsError = !st.adbOnline() || !st.rootReady(),
                    logs = bridge.getLogs()
                )
            }
        }
    }

    fun disableVerityAndReboot() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = "กำลังสั่ง disable-verity และรีสตาร์ทจอรถ...", sysModIsError = false) }
            val res = bridge.disableVerityAndReboot(ip)
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModMsg = res.message(),
                    sysModIsError = !res.ok(),
                    logs = bridge.getLogs()
                )
            }
        }
    }

    fun installSystemGoogleMapsSuite() {
        val st = _ui.value
        val ip = st.ipInput.trim()
        if (ip.isEmpty()) return
        val wv = st.sysWebViewPath.trim().takeIf { it.isNotEmpty() }?.let(::File)
        val mc = st.sysMicroGCorePath.trim().takeIf { it.isNotEmpty() }?.let(::File)
        val mp = st.sysMicroGProxyPath.trim().takeIf { it.isNotEmpty() }?.let(::File)
        val gm = st.sysGmapsPath.trim().takeIf { it.isNotEmpty() }?.let(::File)
        scope.launch {
            _ui.update {
                it.copy(
                    sysModBusy = true,
                    sysModMsg = "กำลังติดตั้งไฟล์ลง /system (อาจใช้เวลา 1-3 นาที)...",
                    sysModIsError = false
                )
            }
            val res = bridge.installSystemGoogleMapsSuite(ip, wv, mc, mp, gm, st.sysRebootAfter)
            val refreshed = if (!st.sysRebootAfter && res.ok()) bridge.checkSystemModCapability(ip) else st.sysModStatus
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = refreshed,
                    sysModMsg = res.message(),
                    sysModIsError = !res.ok(),
                    logs = bridge.getLogs()
                )
            }
        }
    }

    fun restoreSystemGoogleMapsSuite(rebootAfter: Boolean = _ui.value.sysRebootAfter) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isEmpty()) return
        scope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = "กำลังถอนไฟล์ System Mod ออกจาก /system...", sysModIsError = false) }
            val res = bridge.restoreSystemGoogleMapsSuite(ip, rebootAfter)
            val refreshed = if (!rebootAfter && res.ok()) bridge.checkSystemModCapability(ip) else _ui.value.sysModStatus
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = refreshed,
                    sysModMsg = res.message(),
                    sysModIsError = !res.ok(),
                    logs = bridge.getLogs()
                )
            }
        }
    }
}
