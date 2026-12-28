package com.jaecoo.installer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

enum class InstallerLang(val code: String, val label: String) {
    TH("th", "TH"),
    EN("en", "EN")
}

val LocalInstallerLang = compositionLocalOf { InstallerLang.TH }

@Composable
@ReadOnlyComposable
fun tr(th: String, en: String): String =
    if (LocalInstallerLang.current == InstallerLang.EN) en else th

enum class MobileInstallerTab(val label: String) {
    INSTALLER("🚀 ติดตั้ง"),
    SYSTEM_GMAPS("🗺️ Maps (/system)"),
    SERVICE("🔧 เข้าศูนย์"),
    MEDIA("📺 M3U / Media")
}

data class InstallerUiState(
    val activeTab: MobileInstallerTab = MobileInstallerTab.INSTALLER,
    val lang: InstallerLang = InstallerLang.TH,
    val ipInput: String = "",
    val isScanning: Boolean = false,
    val isBusy: Boolean = false,
    val progressPct: Int? = null,
    val statusText: String = "พร้อมเชื่อมต่อจอรถผ่าน Hotspot / Wi-Fi",
    val discovered: List<DiscoveredCar> = emptyList(),
    val telemetry: CarTelemetry? = null,
    val logs: List<String> = listOf("[SYS] Jaecoo Studio Mobile v${BuildConfig.VERSION_NAME} ready."),
    // Service Center (เข้าศูนย์) state
    val svcBusy: Boolean = false,
    val svcProgressText: String? = null,
    val svcStatusMsg: String? = null,
    val svcErrorMsg: String? = null,
    val svcApps: List<MobileSvcAppItem> = emptyList(),
    val svcSelectedPkgs: Set<String> = emptySet(),
    val svcKnownPkgs: Set<String> = emptySet(),
    val svcAutoBackup: Boolean = true,
    val svcLatestBackupName: String = "",
    val svcLatestBackupSizeBytes: Long = 0L,
    val svcLatestBackupCount: Int = 0,
    val transferPercent: Int? = null,
    val transferText: String? = null,
    // Media & M3U Deck state
    val nowTitle: String = "ยังไม่ได้เล่นสื่อ",
    val nowSubtitle: String = "เชื่อมต่อ WIFI :8088 เพื่อควบคุมการเล่น",
    val m3uProfiles: List<MobileM3uProfileItem> = emptyList(),
    val mediaStatusMsg: String? = null,
    val mediaErrorMsg: String? = null,
    // System-mod Google Maps (/system) state
    val sysModBusy: Boolean = false,
    val sysModStatus: CarProvisionClient.MobileSystemModStatus? = null,
    val sysModMsg: String? = null,
    val sysModIsError: Boolean = false,
    val sysWebViewUri: Uri? = null,
    val sysMicroGCoreUri: Uri? = null,
    val sysMicroGProxyUri: Uri? = null,
    val sysGmapsUri: Uri? = null,
    val sysRebootAfter: Boolean = true,
    val svcCleanSystemMod: Boolean = true
)

class InstallerViewModel(private val context: Context) : ViewModel() {
    private val prefs = context.getSharedPreferences("installer_prefs", Context.MODE_PRIVATE)
    private val client = CarProvisionClient(context.applicationContext)
    private var svcPollJob: Job? = null

    private val initialLang = if (prefs.getString("app_lang", "th") == "en") InstallerLang.EN else InstallerLang.TH

    private val _ui = MutableStateFlow(
        InstallerUiState(
            lang = initialLang,
            ipInput = prefs.getString("last_ip", "").orEmpty(),
            statusText = if (initialLang == InstallerLang.EN) "Ready to connect car via Hotspot / Wi-Fi" else "พร้อมเชื่อมต่อจอรถผ่าน Hotspot / Wi-Fi",
            nowTitle = if (initialLang == InstallerLang.EN) "No media playing" else "ยังไม่ได้เล่นสื่อ",
            nowSubtitle = if (initialLang == InstallerLang.EN) "Connect WIFI :8088 to control playback" else "เชื่อมต่อ WIFI :8088 เพื่อควบคุมการเล่น"
        )
    )
    val ui: StateFlow<InstallerUiState> = _ui.asStateFlow()

    fun toggleLang() {
        val next = if (_ui.value.lang == InstallerLang.TH) InstallerLang.EN else InstallerLang.TH
        prefs.edit().putString("app_lang", next.code).apply()
        _ui.update {
            it.copy(
                lang = next,
                statusText = when (it.statusText) {
                    "พร้อมเชื่อมต่อจอรถผ่าน Hotspot / Wi-Fi", "Ready to connect car via Hotspot / Wi-Fi" ->
                        if (next == InstallerLang.EN) "Ready to connect car via Hotspot / Wi-Fi" else "พร้อมเชื่อมต่อจอรถผ่าน Hotspot / Wi-Fi"
                    else -> it.statusText
                },
                nowTitle = when (it.nowTitle) {
                    "ยังไม่ได้เล่นสื่อ", "No media playing" ->
                        if (next == InstallerLang.EN) "No media playing" else "ยังไม่ได้เล่นสื่อ"
                    else -> it.nowTitle
                },
                nowSubtitle = when (it.nowSubtitle) {
                    "เชื่อมต่อ WIFI :8088 เพื่อควบคุมการเล่น", "Connect WIFI :8088 to control playback" ->
                        if (next == InstallerLang.EN) "Connect WIFI :8088 to control playback" else "เชื่อมต่อ WIFI :8088 เพื่อควบคุมการเล่น"
                    else -> it.nowSubtitle
                }
            )
        }
    }

    fun selectTab(tab: MobileInstallerTab) {
        _ui.update { it.copy(activeTab = tab) }
        if (_ui.value.telemetry?.httpOpen == true) {
            if (tab == MobileInstallerTab.SERVICE) refreshServiceStatus()
            if (tab == MobileInstallerTab.MEDIA) refreshMediaState()
        }
        if (tab == MobileInstallerTab.SYSTEM_GMAPS && _ui.value.telemetry?.adbOpen == true && _ui.value.sysModStatus == null) {
            checkSystemModCapability()
        }
    }

    fun updateIp(ip: String) {
        prefs.edit().putString("last_ip", ip.trim()).apply()
        _ui.update { it.copy(ipInput = ip) }
    }

    private fun log(tag: String, msg: String) {
        _ui.update { st ->
            st.copy(logs = (st.logs + "[$tag] $msg").takeLast(80))
        }
    }

    fun scanWifi() {
        if (_ui.value.isScanning) return
        viewModelScope.launch {
            _ui.update { it.copy(isScanning = true, statusText = "กำลังสแกนหารถในวง Wi-Fi / Hotspot...") }
            log("NET", "Scanning local /24 subnets for :5555 and :8088...")
            val cars = client.scanWifiCars()
            _ui.update {
                it.copy(
                    isScanning = false,
                    discovered = cars,
                    statusText = if (cars.isEmpty()) "ไม่พบอุปกรณ์อัตโนมัติ — กรอก IP รถโดยตรง" else "พบ ${cars.size} อุปกรณ์"
                )
            }
            if (cars.isNotEmpty()) {
                selectCar(cars.first().ip)
            }
        }
    }

    fun selectCar(ip: String) {
        updateIp(ip)
        inspectCar()
    }

    fun inspectCar() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = "กำลังตรวจสอบจอรถ $ip...") }
            val probe = client.quickProbe(ip)
            if (probe.httpOpen) {
                refreshServiceStatus()
                refreshMediaState()
            }
            val tel = client.inspectCar(ip)
            _ui.update {
                it.copy(
                    isBusy = false,
                    telemetry = tel,
                    statusText = "ADB: ${if (tel.adbAuthorized) "เปิด (พร้อมสั่งงาน)" else if (tel.adbOpen) "รออนุญาต" else "ปิด"} • WIFI :8088: ${if (tel.httpOpen) "เปิด" else "ปิด"}"
                )
            }
            log("TEL", "IP=$ip ADB=${if (tel.adbAuthorized) "device" else if (tel.adbOpen) "open" else "closed"} HTTP=${tel.httpOpen} Ver=${tel.jaecooVersion.ifBlank { "-" }} Owner=${tel.isDirectOwner}")
            if (tel.httpOpen) {
                refreshServiceStatus()
                refreshMediaState()
            }
        }
    }

    fun installAllInOne() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) {
            log("ERR", "กรุณาระบุ IP รถก่อน")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, progressPct = 0, statusText = "เริ่มติดตั้ง JaecooMedia ครบชุด...") }
            val insRes = client.installBundledJaecooMedia(
                ip = ip,
                onStatus = { s ->
                    _ui.update { it.copy(statusText = s) }
                    log("ADB", s)
                },
                onProgress = { pct -> _ui.update { it.copy(progressPct = pct) } }
            )
            insRes.onFailure { err ->
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ติดตั้งไม่สำเร็จ: ${err.message}") }
                log("ERR", err.message ?: "Install failed")
                return@launch
            }
            log("ADB", "Install Success! Setting Device Owner...")
            val provRes = client.setDeviceOwnerAndPermissions(ip)
            provRes.onSuccess { msg ->
                log("ADB", msg)
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ติดตั้งและตั้งสิทธิ์ครบชุดสำเร็จ!") }
            }.onFailure { err ->
                log("ERR", err.message ?: "Provision failed")
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ลงแอปสำเร็จ แต่ตั้งสิทธิ์ไม่สำเร็จ") }
            }
            inspectCar()
        }
    }

    fun installBundledOnly() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, progressPct = 0, statusText = "กำลังส่ง JaecooMedia.apk...") }
            client.installBundledJaecooMedia(
                ip = ip,
                onStatus = { s -> _ui.update { it.copy(statusText = s) }; log("ADB", s) },
                onProgress = { pct -> _ui.update { it.copy(progressPct = pct) } }
            ).onSuccess {
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ติดตั้ง JaecooMedia สำเร็จ!") }
                log("ADB", "Success")
                inspectCar()
            }.onFailure { err ->
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ผิดพลาด: ${err.message}") }
                log("ERR", err.message ?: "Error")
            }
        }
    }

    fun installPickedApk(uri: Uri) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) {
            log("ERR", "กรุณาระบุ IP รถก่อน")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, progressPct = 0, statusText = "กำลังส่งไฟล์ .apk ที่เลือก...") }
            client.installUriApk(
                ip = ip,
                uri = uri,
                onStatus = { s -> _ui.update { it.copy(statusText = s) }; log("ADB", s) },
                onProgress = { pct -> _ui.update { it.copy(progressPct = pct) } }
            ).onSuccess {
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ติดตั้ง APK สำเร็จ!") }
                inspectCar()
            }.onFailure { err ->
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "ผิดพลาด: ${err.message}") }
                log("ERR", err.message ?: "Error")
            }
        }
    }

    fun setDeviceOwnerOnly() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = "กำลังตั้ง Device Owner...") }
            client.setDeviceOwnerAndPermissions(ip)
                .onSuccess { msg ->
                    log("ADB", msg)
                    _ui.update { it.copy(isBusy = false, statusText = "ดำเนินการตั้งสิทธิ์เสร็จสิ้น") }
                    inspectCar()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Error")
                    _ui.update { it.copy(isBusy = false, statusText = "ผิดพลาด: ${err.message}") }
                }
        }
    }

    // --- Service Center (เข้าศูนย์) ViewModel Operations ---

    fun refreshServiceStatus() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            client.fetchServiceStatus(ip).onSuccess { st ->
                val curPkgs = st.userApps.map { it.packageName }.toSet()
                val prevSel = _ui.value.svcSelectedPkgs
                val prevKnown = _ui.value.svcKnownPkgs
                val nextSelected = buildSet {
                    prevSel.forEach { if (it in curPkgs) add(it) }
                    st.userApps.forEach { if (it.packageName !in prevKnown) add(it.packageName) }
                }
                _ui.update { cur ->
                    cur.copy(
                        telemetry = cur.telemetry?.copy(httpOpen = true, isDirectOwner = st.isDirectOwner),
                        svcBusy = st.isBusy,
                        svcProgressText = st.progressText.takeIf { s -> s.isNotBlank() },
                        svcStatusMsg = st.statusMessage.takeIf { s -> s.isNotBlank() } ?: cur.svcStatusMsg,
                        svcErrorMsg = st.errorMessage.takeIf { s -> s.isNotBlank() },
                        svcLatestBackupName = st.latestBackupName,
                        svcLatestBackupSizeBytes = st.latestBackupSizeBytes,
                        svcLatestBackupCount = st.latestBackupAppCount,
                        svcApps = st.userApps,
                        svcSelectedPkgs = nextSelected,
                        svcKnownPkgs = curPkgs
                    )
                }
                if (st.isBusy) {
                    svcPollJob?.cancel()
                    svcPollJob = viewModelScope.launch {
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
        if (ip.isBlank()) return
        val pkgs = _ui.value.svcSelectedPkgs.toList()
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcStatusMsg = null, svcProgressText = "กำลังสั่งสำรองข้อมูล ${pkgs.size} แอปบนรถ...") }
            client.triggerServiceBackup(ip, pkgs)
                .onSuccess {
                    log("SVC", "Started backup (${pkgs.size} apps)")
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 180)
                    refreshServiceStatus()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Backup failed")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "สำรองข้อมูลไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun downloadBackupToPhone() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, svcErrorMsg = null, transferPercent = 0, transferText = "กำลังโหลดไฟล์ .zip ลงมือถือ...") }
            client.downloadLatestBackupToPhone(ip) { pct, got, total ->
                val gotMb = String.format(Locale.US, "%.1f", got / (1024.0 * 1024.0))
                val totMb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                _ui.update {
                    it.copy(
                        transferPercent = pct,
                        transferText = "กำลังโหลด .zip ลงมือถือ • $pct% ($gotMb / $totMb MB)"
                    )
                }
            }.onSuccess { path ->
                log("HTTP", "Saved backup to $path")
                _ui.update {
                    it.copy(
                        isBusy = false,
                        transferPercent = null,
                        transferText = null,
                        svcStatusMsg = "บันทึกไฟล์สำรองไว้ในเครื่องแล้ว: $path",
                        statusText = "บันทึก $path สำเร็จ"
                    )
                }
            }.onFailure { err ->
                log("ERR", err.message ?: "Download failed")
                _ui.update {
                    it.copy(
                        isBusy = false,
                        transferPercent = null,
                        transferText = null,
                        svcErrorMsg = "ดาวน์โหลด .zip ไม่สำเร็จ: ${err.message}",
                        statusText = "ผิดพลาด: ${err.message}"
                    )
                }
            }
        }
    }

    fun cleanForService(mode: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        val pkgs = _ui.value.svcSelectedPkgs.toList()
        if (pkgs.isEmpty()) {
            _ui.update { it.copy(svcErrorMsg = "กรุณาเลือกแอปอย่างน้อย 1 แอป") }
            return
        }
        val autoBackup = _ui.value.svcAutoBackup
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcStatusMsg = null, svcProgressText = if (mode == "hide") "กำลังซ่อนแอปที่เลือก..." else "กำลังลบแอปเสริมที่เลือก...") }
            client.cleanForService(ip, mode, autoBackup, pkgs)
                .onSuccess {
                    log("SVC", "Clean mode=$mode autoBackup=$autoBackup count=${pkgs.size}")
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 180)
                    refreshServiceStatus()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Clean failed")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "เตรียมรถเข้าศูนย์ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun restoreHiddenApps() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcStatusMsg = null, svcProgressText = "กำลังเปิดแสดงแอปที่ซ่อนไว้...") }
            client.restoreHiddenApps(ip)
                .onSuccess {
                    log("SVC", "Restoring hidden apps...")
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 90)
                    refreshServiceStatus()
                }
                .onFailure { err ->
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "เลิกซ่อนแอปไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun restoreLocalBackup() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcStatusMsg = null, svcProgressText = "กำลังกู้คืนจากไฟล์สำรองล่าสุดบนรถ...") }
            client.restoreLocalBackup(ip)
                .onSuccess {
                    log("SVC", "Restoring local backup on car...")
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 180)
                    refreshServiceStatus()
                }
                .onFailure { err ->
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "กู้คืนจากไฟล์บนรถไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun forceStopCarApp(app: MobileSvcAppItem) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcProgressText = "กำลังบังคับหยุด ${app.label}...") }
            client.forceStopApp(ip, app.packageName)
                .onSuccess {
                    log("APP", "Force Stop OK: ${app.packageName}")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcStatusMsg = "บังคับหยุดแอป ${app.label} เรียบร้อยแล้ว") }
                }
                .onFailure { err ->
                    log("ERR", "Force Stop failed: ${err.message}")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "บังคับหยุด ${app.label} ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun uninstallSingleCarApp(app: MobileSvcAppItem) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(svcBusy = true, svcErrorMsg = null, svcProgressText = "กำลังถอนการติดตั้ง ${app.label}...") }
            client.uninstallSingleApp(ip, app.packageName)
                .onSuccess {
                    log("APP", "Uninstall OK: ${app.packageName}")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcStatusMsg = "ถอนการติดตั้ง ${app.label} เรียบร้อยแล้ว") }
                    refreshServiceStatus()
                }
                .onFailure { err ->
                    log("ERR", "Uninstall failed: ${err.message}")
                    _ui.update { it.copy(svcBusy = false, svcProgressText = null, svcErrorMsg = "ถอนการติดตั้ง ${app.label} ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun factoryResetCarToStock() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        val selectedPkgs = _ui.value.svcSelectedPkgs.toSet()
        val autoBackup = _ui.value.svcAutoBackup

        viewModelScope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    svcBusy = true,
                    svcErrorMsg = null,
                    svcStatusMsg = null,
                    svcProgressText = "กำลังตรวจสอบการเชื่อมต่อรถก่อนคืนค่าเดิม..."
                )
            }

            val probe0 = client.quickProbe(ip)
            if (!probe0.httpOpen && !probe0.adbOpen) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        svcBusy = false,
                        svcProgressText = null,
                        svcErrorMsg = "ไม่สามารถเชื่อมต่อรถได้ กรุณาเช็ก Wi-Fi / ADB (:5555) หรือ HTTP (:8088) แล้วลองใหม่"
                    )
                }
                return@launch
            }

            var savedPhonePath = ""

            // 1) Backup on car + download .zip to phone Downloads BEFORE deleting anything
            if (probe0.httpOpen && autoBackup) {
                _ui.update { it.copy(svcProgressText = "1/5 กำลังสำรองไฟล์ .zip บนรถ...") }
                val bkRes = client.triggerServiceBackup(ip, selectedPkgs)
                if (bkRes.isFailure) {
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            svcBusy = false,
                            svcProgressText = null,
                            svcErrorMsg = "สำรองข้อมูลบนรถไม่สำเร็จ (${bkRes.exceptionOrNull()?.message}) — ยกเลิกการล้างรถเพื่อความปลอดภัย"
                        )
                    }
                    return@launch
                }
                delay(700L)
                waitUntilCarServiceIdle(ip, maxWaitSeconds = 180)

                _ui.update { it.copy(svcProgressText = "2/5 กำลังโหลดไฟล์ .zip เก็บลงมือถือ...", transferPercent = 0) }
                val dlRes = client.downloadLatestBackupToPhone(ip) { pct, got, total ->
                    val gotMb = String.format(Locale.US, "%.1f", got / (1024.0 * 1024.0))
                    val totMb = String.format(Locale.US, "%.1f", total / (1024.0 * 1024.0))
                    _ui.update {
                        it.copy(
                            transferPercent = pct,
                            transferText = "กำลังโหลด .zip ลงมือถือ • $pct% ($gotMb / $totMb MB)"
                        )
                    }
                }
                _ui.update { it.copy(transferPercent = null, transferText = null) }
                if (dlRes.isFailure) {
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            svcBusy = false,
                            svcProgressText = null,
                            svcErrorMsg = "ดาวน์โหลดไฟล์ .zip ลงมือถือไม่สำเร็จ (${dlRes.exceptionOrNull()?.message}) — ยกเลิกการล้างรถเพื่อความปลอดภัย"
                        )
                    }
                    return@launch
                }
                savedPhonePath = dlRes.getOrDefault("")
                log("SVC", "Backup saved to phone: $savedPhonePath")
            }

            // 2) Run in-app factory reset on car (unhide all OEM apps + clear Device Owner)
            if (probe0.httpOpen) {
                val stPre = client.fetchServiceStatus(ip).getOrNull()
                val apiRev = stPre?.apiRevision ?: 1
                _ui.update { it.copy(svcProgressText = "3/5 กำลังเปิดแสดงแอประบบเดิม และล้างสิทธิ์ Device Owner...") }

                var code = if (apiRev < 2 && probe0.adbOpen) {
                    404
                } else {
                    client.postFactoryResetHttp(
                        ip = ip,
                        autoBackup = false,
                        promptSelfDelete = !probe0.adbOpen,
                        packages = selectedPkgs
                    ).getOrDefault(500)
                }

                // If older JaecooMedia version lacks apiRevision >= 2 and ADB is available, upgrade it silently first
                if (code == 404 && probe0.adbOpen) {
                    _ui.update { it.copy(svcProgressText = "3/5 กำลังอัปเดตตัวช่วยปลดสิทธิ์บนรถ...") }
                    val upg = client.installBundledJaecooMedia(ip, onStatus = { log("RESET", it) }, onProgress = {})
                    if (upg.isSuccess && client.launchJaecooMediaAndWaitHttp(ip, maxWaitSeconds = 15)) {
                        code = client.postFactoryResetHttp(
                            ip = ip,
                            autoBackup = false,
                            promptSelfDelete = false,
                            packages = selectedPkgs
                        ).getOrDefault(500)
                    }
                }

                if (code == 200) {
                    delay(700L)
                    waitUntilCarServiceIdle(ip, maxWaitSeconds = 120)
                } else {
                    client.restoreHiddenApps(ip)
                    delay(1_200L)
                }
            }

            // 3) Over Wi-Fi ADB: remove user apps + Dhizuku + JaecooMedia cleanly (100% stock!)
            val adbResult = client.runAdbFactoryResetCleanup(ip, selectedPkgs) { statusMsg ->
                _ui.update { it.copy(svcProgressText = statusMsg) }
                log("RESET", statusMsg)
            }

            var sysModCleaned = false
            val failedList = adbResult.failedPkgs.toMutableList()
            if (adbResult.adbExecuted && _ui.value.svcCleanSystemMod) {
                val cap = client.checkSystemModCapability(ip)
                if (cap.modInstalled) {
                    _ui.update { it.copy(svcProgressText = "5/5 กำลังถอน System WebView / microG ออกจาก /system...") }
                    val sysRes = client.restoreSystemGoogleMapsSuite(ip, rebootAfter = false) { msg ->
                        _ui.update { it.copy(svcProgressText = msg) }
                    }
                    sysModCleaned = sysRes.ok
                    if (!sysRes.ok) failedList.add("system-mod: ${sysRes.message}")
                }
            }

            // 4) Re-probe car after reset
            val telAfter = client.inspectCar(ip)
            val allClean = failedList.isEmpty() && (!telAfter.httpOpen || adbResult.jaecooRemoved)

            val doneMsg = if (allClean) {
                buildString {
                    append("คืนรถเดิม 100% เรียบร้อยแล้ว!")
                    if (adbResult.removedPkgs.isNotEmpty()) append(" • ลบแอปเสริม ${adbResult.removedPkgs.size} แอป")
                    if (adbResult.dhizukuRemoved) append(" • ลบ Dhizuku")
                    if (adbResult.jaecooRemoved) append(" • ลบ JaecooMedia")
                    if (sysModCleaned) append(" • ล้าง /system (WebView/microG)")
                    if (savedPhonePath.isNotBlank()) append(" • เก็บ .zip ไว้ที่ $savedPhonePath")
                }
            } else null

            val errMsg = if (doneMsg == null) {
                buildString {
                    append("ดำเนินการยังไม่สมบูรณ์: ")
                    if (failedList.isNotEmpty()) {
                        append("ลบไม่สำเร็จ (${failedList.joinToString(", ")})")
                    } else if (telAfter.httpOpen) {
                        append("JaecooMedia ยังทำงานอยู่บนรถ (:8088)")
                    }
                    if (!adbResult.adbExecuted) {
                        append(" — กรุณาเช็กการเชื่อม ADB :5555 บนหน้าจอรถ (กด Allow) แล้วลองใหม่")
                    }
                }
            } else null

            _ui.update { cur ->
                cur.copy(
                    isBusy = false,
                    svcBusy = false,
                    svcProgressText = null,
                    svcStatusMsg = doneMsg,
                    svcErrorMsg = errMsg,
                    telemetry = telAfter,
                    svcApps = if (!telAfter.httpOpen) emptyList() else cur.svcApps,
                    svcSelectedPkgs = if (!telAfter.httpOpen) emptySet() else cur.svcSelectedPkgs,
                    svcKnownPkgs = if (!telAfter.httpOpen) emptySet() else cur.svcKnownPkgs,
                    statusText = doneMsg ?: errMsg ?: cur.statusText
                )
            }
            if (doneMsg != null) log("RESET", doneMsg) else if (errMsg != null) log("ERR", errMsg)
            if (telAfter.httpOpen) {
                refreshServiceStatus()
            }
        }
    }

    fun fullRestoreFromZipAfterService(uri: Uri) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) {
            log("ERR", "กรุณาระบุ IP รถก่อน")
            return
        }
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    isBusy = true,
                    svcBusy = true,
                    svcErrorMsg = null,
                    svcStatusMsg = null,
                    svcProgressText = "1/4 กำลังตรวจสอบการติดตั้ง JaecooMedia บนรถ..."
                )
            }

            var httpReady = client.quickProbe(ip).httpOpen
            if (!httpReady) {
                _ui.update { it.copy(svcProgressText = "2/4 กำลังติดตั้ง JaecooMedia ลงรถผ่าน Wi-Fi ADB...", progressPct = 0) }
                val insRes = client.installBundledJaecooMedia(
                    ip = ip,
                    onStatus = { s ->
                        _ui.update { it.copy(svcProgressText = "2/4 $s") }
                        log("ADB", s)
                    },
                    onProgress = { pct -> _ui.update { it.copy(progressPct = pct) } }
                )
                _ui.update { it.copy(progressPct = null) }
                if (insRes.isFailure) {
                    val err = insRes.exceptionOrNull()?.message ?: "Install failed"
                    log("ERR", err)
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            svcBusy = false,
                            svcProgressText = null,
                            svcErrorMsg = "ติดตั้ง JaecooMedia ไม่สำเร็จ: $err"
                        )
                    }
                    return@launch
                }

                _ui.update { it.copy(svcProgressText = "3/4 กำลังตั้ง Device Owner และเปิดแอป JaecooMedia...") }
                client.setDeviceOwnerAndPermissions(ip).onSuccess { log("ADB", it) }
                httpReady = client.launchJaecooMediaAndWaitHttp(ip, maxWaitSeconds = 15)
            }

            if (!httpReady) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        svcBusy = false,
                        svcProgressText = null,
                        svcErrorMsg = "เปิดเซิร์ฟเวอร์ JaecooMedia :8088 ไม่สำเร็จ กรุณาเปิดแอป JaecooMedia บนจอรถแล้วลองใหม่"
                    )
                }
                return@launch
            }

            _ui.update { it.copy(svcProgressText = "4/4 กำลังอัปโหลดไฟล์ .zip และกู้คืนแอปทั้งหมด...", transferPercent = 0) }
            val upRes = client.uploadBackupZipToCar(ip, uri) { pct ->
                _ui.update {
                    it.copy(
                        transferPercent = pct,
                        transferText = "กำลังอัปโหลด .zip • $pct%"
                    )
                }
            }
            _ui.update { it.copy(transferPercent = null, transferText = null) }

            upRes.onSuccess { msg ->
                log("HTTP", msg)
                delay(700L)
                waitUntilCarServiceIdle(ip, maxWaitSeconds = 240)
                _ui.update { it.copy(isBusy = false, svcBusy = false, svcProgressText = null, svcStatusMsg = msg, statusText = msg) }
                inspectCar()
            }.onFailure { err ->
                log("ERR", err.message ?: "Restore failed")
                _ui.update {
                    it.copy(
                        isBusy = false,
                        svcBusy = false,
                        svcProgressText = null,
                        svcErrorMsg = "กู้คืนค่าไม่สำเร็จ: ${err.message}"
                    )
                }
            }
        }
    }

    fun dismissCoffee() = Unit

    fun openCarApp() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == InstallerLang.EN
        if (ip.isBlank()) {
            _ui.update { it.copy(statusText = if (isEn) "Please enter car IP first" else "กรุณาระบุ IP รถก่อน") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = if (isEn) "Opening JaecooMedia on car..." else "กำลังเปิดแอป JaecooMedia บนจอรถ...") }
            client.openCarApp(ip)
                .onSuccess {
                    log("UTILITY", "Opened JaecooMedia on $ip")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Opened JaecooMedia on car screen" else "เปิดแอป JaecooMedia บนจอรถแล้ว") }
                }
                .onFailure { err ->
                    log("ERR", "Open App failed: ${err.message}")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Open App failed: ${err.message}" else "เปิดแอปไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun goCarHome() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == InstallerLang.EN
        if (ip.isBlank()) {
            _ui.update { it.copy(statusText = if (isEn) "Please enter car IP first" else "กรุณาระบุ IP รถก่อน") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = if (isEn) "Returning to Car Home..." else "กำลังสลับกลับหน้าโฮมรถ...") }
            client.goCarHome(ip)
                .onSuccess {
                    log("UTILITY", "Sent HOME keyevent to $ip")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Returned to Car Home" else "กลับหน้าโฮมรถแล้ว") }
                }
                .onFailure { err ->
                    log("ERR", "Car Home failed: ${err.message}")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Return Home failed: ${err.message}" else "กลับหน้าโฮมไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun openCarWifiSettings() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == InstallerLang.EN
        if (ip.isBlank()) {
            _ui.update { it.copy(statusText = if (isEn) "Please enter car IP first" else "กรุณาระบุ IP รถก่อน") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = if (isEn) "Opening Car Wi-Fi Settings..." else "กำลังเปิดหน้าเลือก Wi-Fi บนจอรถ...") }
            client.openCarWifiSettings(ip)
                .onSuccess {
                    log("UTILITY", "Opened Wi-Fi settings on $ip")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Opened Car Wi-Fi Settings" else "เปิดหน้าเลือก Wi-Fi บนจอรถแล้ว") }
                }
                .onFailure { err ->
                    log("ERR", "Open Wi-Fi failed: ${err.message}")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Open Car Wi-Fi failed: ${err.message}" else "เปิดหน้าเลือก Wi-Fi ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun openCarSystemSettings() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == InstallerLang.EN
        if (ip.isBlank()) {
            _ui.update { it.copy(statusText = if (isEn) "Please enter car IP first" else "กรุณาระบุ IP รถก่อน") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = if (isEn) "Opening Car System Settings..." else "กำลังเปิดหน้า System บนจอรถ...") }
            client.openCarSystemSettings(ip)
                .onSuccess {
                    log("UTILITY", "Opened System settings on $ip")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Opened Car System Settings" else "เปิดหน้า System บนจอรถแล้ว") }
                }
                .onFailure { err ->
                    log("ERR", "Open System failed: ${err.message}")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Open Car System failed: ${err.message}" else "เปิดหน้า System ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun rebootCarHeadUnit() {
        val ip = _ui.value.ipInput.trim()
        val isEn = _ui.value.lang == InstallerLang.EN
        if (ip.isBlank()) {
            _ui.update { it.copy(statusText = if (isEn) "Please enter car IP first" else "กรุณาระบุ IP รถก่อน") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = if (isEn) "Rebooting car head unit..." else "กำลังสั่งรีสตาร์ทจอรถ...") }
            client.rebootCarHeadUnit(ip)
                .onSuccess {
                    log("UTILITY", "Sent reboot command to $ip")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Reboot command sent! Wait for head unit to restart." else "ส่งคำสั่งรีสตาร์ทจอรถแล้ว กรุณารอหน้าจอบูตใหม่") }
                }
                .onFailure { err ->
                    log("ERR", "Reboot failed: ${err.message}")
                    _ui.update { it.copy(isBusy = false, statusText = if (isEn) "Reboot failed: ${err.message}" else "สั่งรีสตาร์ทจอรถไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun uploadBackupZip(uri: Uri) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, svcBusy = true, svcErrorMsg = null, progressPct = 0, transferPercent = 0, statusText = "กำลังอัปโหลดไฟล์สำรอง .zip...", transferText = "กำลังอัปโหลด .zip...") }
            client.uploadBackupZipToCar(ip, uri) { pct ->
                _ui.update { it.copy(progressPct = pct, transferPercent = pct, statusText = "กำลังอัปโหลด .zip • $pct%", transferText = "กำลังอัปโหลด .zip • $pct%") }
            }.onSuccess { msg ->
                log("HTTP", msg)
                delay(700L)
                waitUntilCarServiceIdle(ip, maxWaitSeconds = 240)
                _ui.update { it.copy(isBusy = false, svcBusy = false, progressPct = null, transferPercent = null, transferText = null, statusText = msg, svcStatusMsg = msg) }
                refreshServiceStatus()
            }.onFailure { err ->
                log("ERR", err.message ?: "Upload failed")
                _ui.update { it.copy(isBusy = false, svcBusy = false, progressPct = null, transferPercent = null, transferText = null, statusText = "อัปโหลดไม่สำเร็จ: ${err.message}", svcErrorMsg = "อัปโหลดไม่สำเร็จ: ${err.message}") }
            }
        }
    }

    // --- Media & M3U Deck Operations ---

    fun refreshMediaState() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            client.fetchMediaState(ip).onSuccess { st ->
                _ui.update {
                    it.copy(
                        telemetry = it.telemetry?.copy(httpOpen = true),
                        nowTitle = st.nowTitle,
                        nowSubtitle = st.nowSubtitle,
                        m3uProfiles = st.m3uProfiles
                    )
                }
            }
        }
    }

    fun carMediaPost(path: String, jsonBody: JSONObject = JSONObject()) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(mediaErrorMsg = null) }
            client.postMediaPlayerAction(ip, path, jsonBody)
                .onSuccess { refreshMediaState() }
                .onFailure { err ->
                    _ui.update { it.copy(mediaErrorMsg = err.message) }
                    log("ERR", err.message ?: "Media command failed")
                }
        }
    }

    fun pushM3uProfile(name: String, url: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        if (url.isBlank()) {
            _ui.update { it.copy(mediaErrorMsg = "กรุณาใส่ลิงก์ .m3u / .m3u8") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, mediaErrorMsg = null, mediaStatusMsg = "กำลังส่งลิงก์ M3U เข้ารถ...") }
            client.pushM3uProfile(ip, name, url)
                .onSuccess {
                    log("M3U", "Added profile: ${name.ifBlank { url }}")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = "เพิ่มโปรไฟล์ M3U สำเร็จ!") }
                    refreshMediaState()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Add M3U failed")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = null, mediaErrorMsg = "เพิ่ม M3U ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun importM3uFile(name: String, uri: Uri) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, mediaErrorMsg = null, mediaStatusMsg = "กำลังนำเข้าไฟล์ M3U เข้ารถ...") }
            client.importM3uFromUri(ip, name, uri)
                .onSuccess { finalName ->
                    log("M3U", "Imported file profile: $finalName")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = "นำเข้าโปรไฟล์ $finalName สำเร็จ!") }
                    refreshMediaState()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Import M3U failed")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = null, mediaErrorMsg = "นำเข้าไฟล์ M3U ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun updateM3uProfile(profileId: String, name: String, location: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        if (name.isBlank()) {
            _ui.update { it.copy(mediaErrorMsg = "กรุณากรอกชื่อโปรไฟล์") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, mediaErrorMsg = null, mediaStatusMsg = "กำลังบันทึกการแก้ไขโปรไฟล์ M3U...") }
            client.updateM3uProfile(ip, profileId, name, location)
                .onSuccess {
                    log("M3U", "Updated profile: $name")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = "บันทึกการแก้ไขโปรไฟล์ M3U สำเร็จ!") }
                    refreshMediaState()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Update M3U failed")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = null, mediaErrorMsg = "แก้ไขโปรไฟล์ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun refreshM3uProfile(profileId: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, mediaErrorMsg = null, mediaStatusMsg = "กำลังอัปเดตรายการช่อง M3U...") }
            client.refreshM3uProfile(ip, profileId)
                .onSuccess {
                    log("M3U", "Refreshed profile $profileId")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = "อัปเดตโปรไฟล์ M3U แล้ว!") }
                    refreshMediaState()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Refresh M3U failed")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = null, mediaErrorMsg = "อัปเดตไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    fun deleteM3uProfile(profileId: String) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, mediaErrorMsg = null) }
            client.deleteM3uProfile(ip, profileId)
                .onSuccess {
                    log("M3U", "Deleted profile $profileId")
                    _ui.update { it.copy(isBusy = false, mediaStatusMsg = "ลบโปรไฟล์ M3U แล้ว") }
                    refreshMediaState()
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Delete M3U failed")
                    _ui.update { it.copy(isBusy = false, mediaErrorMsg = "ลบโปรไฟล์ไม่สำเร็จ: ${err.message}") }
                }
        }
    }

    private suspend fun waitUntilCarServiceIdle(ip: String, maxWaitSeconds: Int) {
        for (i in 0 until maxWaitSeconds) {
            delay(1_200L)
            val st = client.fetchServiceStatus(ip).getOrNull() ?: break
            if (st.progressText.isNotBlank()) {
                _ui.update { it.copy(svcProgressText = st.progressText) }
            }
            if (!st.isBusy) {
                _ui.update { cur ->
                    cur.copy(
                        svcBusy = false,
                        svcProgressText = null,
                        svcStatusMsg = st.statusMessage.takeIf { s -> s.isNotBlank() } ?: cur.svcStatusMsg,
                        svcErrorMsg = st.errorMessage.takeIf { s -> s.isNotBlank() },
                        svcLatestBackupName = st.latestBackupName,
                        svcLatestBackupSizeBytes = st.latestBackupSizeBytes,
                        svcLatestBackupCount = st.latestBackupAppCount,
                        svcApps = st.userApps
                    )
                }
                break
            }
        }
    }

    // --- System-Mod Google Maps (/system) Actions ---

    fun setSysWebViewUri(uri: Uri?) = _ui.update { it.copy(sysWebViewUri = uri) }
    fun setSysMicroGCoreUri(uri: Uri?) = _ui.update { it.copy(sysMicroGCoreUri = uri) }
    fun setSysMicroGProxyUri(uri: Uri?) = _ui.update { it.copy(sysMicroGProxyUri = uri) }
    fun setSysGmapsUri(uri: Uri?) = _ui.update { it.copy(sysGmapsUri = uri) }
    fun setSysRebootAfter(v: Boolean) = _ui.update { it.copy(sysRebootAfter = v) }
    fun setSvcCleanSystemMod(v: Boolean) = _ui.update { it.copy(svcCleanSystemMod = v) }

    fun checkSystemModCapability() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) {
            log("ERR", "กรุณาระบุ IP รถก่อน")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = null, sysModIsError = false) }
            val st = client.checkSystemModCapability(ip)
            log("SYSMOD", st.summary)
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = st,
                    sysModMsg = st.summary,
                    sysModIsError = !st.adbOnline || !st.rootReady
                )
            }
        }
    }

    fun disableVerityAndReboot() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = "กำลังสั่ง disable-verity และรีสตาร์ทจอรถ...", sysModIsError = false) }
            val res = client.disableVerityAndReboot(ip)
            log("SYSMOD", res.message)
            _ui.update { it.copy(sysModBusy = false, sysModMsg = res.message, sysModIsError = !res.ok) }
        }
    }

    fun installSystemGoogleMapsSuite() {
        val st = _ui.value
        val ip = st.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = "กำลังติดตั้งไฟล์ลง /system...", sysModIsError = false) }
            val res = client.installSystemGoogleMapsSuite(
                ip = ip,
                webviewUri = st.sysWebViewUri,
                microGCoreUri = st.sysMicroGCoreUri,
                microGProxyUri = st.sysMicroGProxyUri,
                gmapsUri = st.sysGmapsUri,
                rebootAfter = st.sysRebootAfter
            ) { msg ->
                _ui.update { it.copy(sysModMsg = msg) }
            }
            log("SYSMOD", res.message)
            val refreshed = if (!st.sysRebootAfter && res.ok) client.checkSystemModCapability(ip) else st.sysModStatus
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = refreshed,
                    sysModMsg = res.message,
                    sysModIsError = !res.ok
                )
            }
        }
    }

    fun restoreSystemGoogleMapsSuite(rebootAfter: Boolean = _ui.value.sysRebootAfter) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(sysModBusy = true, sysModMsg = "กำลังถอนไฟล์ System Mod ออกจาก /system...", sysModIsError = false) }
            val res = client.restoreSystemGoogleMapsSuite(ip, rebootAfter) { msg ->
                _ui.update { it.copy(sysModMsg = msg) }
            }
            log("SYSMOD", res.message)
            val refreshed = if (!rebootAfter && res.ok) client.checkSystemModCapability(ip) else _ui.value.sysModStatus
            _ui.update {
                it.copy(
                    sysModBusy = false,
                    sysModStatus = refreshed,
                    sysModMsg = res.message,
                    sysModIsError = !res.ok
                )
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val ctx = LocalContext.current
            val vm: InstallerViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return InstallerViewModel(ctx.applicationContext) as T
                    }
                }
            )
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF7C3AED),
                    secondary = Color(0xFF06B6D4),
                    background = Color(0xFF060913),
                    surface = Color(0xFF0F172A)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF060913)) {
                    InstallerScreen(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstallerScreen(vm: InstallerViewModel) {
    val ui by vm.ui.collectAsState()
    CompositionLocalProvider(LocalInstallerLang provides ui.lang) {
        InstallerScreenBody(vm = vm, ui = ui)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstallerScreenBody(vm: InstallerViewModel, ui: InstallerUiState) {

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.installPickedApk(uri)
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.uploadBackupZip(uri)
    }
    val fullRestoreZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.fullRestoreFromZipAfterService(uri)
    }
    var pendingM3uImportName by remember { mutableStateOf("") }
    val m3uFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importM3uFile(pendingM3uImportName, uri)
    }
    var pendingSysSlot by remember { mutableStateOf("") }
    val sysApkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            when (pendingSysSlot) {
                "webview" -> vm.setSysWebViewUri(uri)
                "microg_core" -> vm.setSysMicroGCoreUri(uri)
                "microg_proxy" -> vm.setSysMicroGProxyUri(uri)
                "gmaps" -> vm.setSysGmapsUri(uri)
            }
        }
    }

    var showConfirmUninstallSelected by remember { mutableStateOf(false) }
    var showConfirmFactoryReset by remember { mutableStateOf(false) }
    var showConfirmRebootCar by remember { mutableStateOf(false) }
    var showCoffeeDialog by remember { mutableStateOf(false) }
    var pendingUninstallApp by remember { mutableStateOf<MobileSvcAppItem?>(null) }

    val ctx = LocalContext.current
    val kofiUrl = "https://ko-fi.com/jaecoomedia"
    val kofiQrBitmap = remember { generateInstallerQrBitmap(kofiUrl, 380)?.asImageBitmap() }
    var coffeePayMode by remember(ui.lang, showCoffeeDialog) {
        mutableStateOf(if (ui.lang == InstallerLang.EN) "kofi" else "promptpay")
    }

    if (showCoffeeDialog) {
        AlertDialog(
            onDismissRequest = { showCoffeeDialog = false },
            containerColor = Color(0xFF0F172A),
            title = {
                Text("☕ Buy Me a Coffee", color = Color(0xFFFFDD00), fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        tr(
                            "เลี้ยงกาแฟสนับสนุนผู้พัฒนา JaecooStudio Mobile & JaecooMedia",
                            "Support the JaecooStudio Mobile & JaecooMedia developer"
                        ),
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF162038))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(10.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "promptpay" to tr("🇹🇭 PromptPay", "🇹🇭 PromptPay"),
                            "kofi" to tr("☕ Ko-fi (บัตร/สากล)", "☕ Ko-fi (Card)")
                        ).forEach { (key, label) ->
                            val selected = coffeePayMode == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) Color(0xFFFFDD00) else Color.Transparent)
                                    .clickable { coffeePayMode = key }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (selected) Color(0xFF1F1400) else Color(0xFF94A3B8),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(2.dp, Color(0xFFFFDD00), RoundedCornerShape(16.dp))
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coffeePayMode == "promptpay") {
                            Image(
                                painter = painterResource(id = R.drawable.qr_promptpay),
                                contentDescription = "PromptPay QR",
                                modifier = Modifier.size(180.dp)
                            )
                        } else if (kofiQrBitmap != null) {
                            Image(
                                bitmap = kofiQrBitmap,
                                contentDescription = "Ko-fi QR",
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.size(180.dp)
                            )
                        }
                    }

                    if (coffeePayMode == "promptpay") {
                        Text(
                            tr("สแกน PromptPay QR ด้วยแอปธนาคารในไทยได้เลยครับ", "Scan PromptPay QR with any Thai banking app"),
                            color = Color(0xFFFDE68A),
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Button(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(kofiUrl)))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFFDD00),
                                contentColor = Color(0xFF1F1400)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                tr("☕ เปิดหน้า Ko-fi (jaecoomedia)", "☕ Open Ko-fi (jaecoomedia)"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                        }
                        Text(
                            tr("รองรับ Visa / Mastercard / Apple Pay / Google Pay • กำหนดยอดเองได้", "Supports Visa / Mastercard / Apple Pay / Google Pay"),
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCoffeeDialog = false }) {
                    Text(tr("ปิด", "Close"), color = Color(0xFF67E8F9), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showConfirmUninstallSelected) {
        AlertDialog(
            onDismissRequest = { showConfirmUninstallSelected = false },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("ยืนยันลบแอปเสริมที่เลือก?", "Uninstall Selected Apps?"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "ระบบจะสำรองไฟล์ .zip ลงบนรถก่อน (ถ้าเปิด Auto-Backup) แล้วถอนการติดตั้งแอปที่เลือก ${ui.svcSelectedPkgs.size} แอป",
                        "Backup .zip on head unit first (if enabled), then uninstall ${ui.svcSelectedPkgs.size} selected apps."
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmUninstallSelected = false
                        vm.cleanForService("uninstall")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E))
                ) { Text(tr("ยืนยันลบแอป", "Confirm Uninstall"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUninstallSelected = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    pendingUninstallApp?.let { targetApp ->
        AlertDialog(
            onDismissRequest = { pendingUninstallApp = null },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("ยืนยันลบแอปนี้?", "Uninstall This App?"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "ต้องการถอนการติดตั้ง ${targetApp.label}\n(${targetApp.packageName}) ออกจากจอรถหรือไม่?",
                        "Uninstall ${targetApp.label}\n(${targetApp.packageName}) from head unit?"
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val a = targetApp
                        pendingUninstallApp = null
                        vm.uninstallSingleCarApp(a)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E))
                ) { Text(tr("ลบแอปนี้", "Uninstall"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstallApp = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    if (showConfirmFactoryReset) {
        AlertDialog(
            onDismissRequest = { showConfirmFactoryReset = false },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("ยืนยันคืนรถเดิม 100% ก่อนเข้าศูนย์?", "Restore 100% Factory Stock?"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "ระบบจะดำเนินการตามลำดับ:\n" +
                            "1. สำรองแอปที่เลือก + ตั้งค่าทั้งหมด แล้วโหลดไฟล์ .zip เก็บลงมือถือ (โฟลเดอร์ Downloads)\n" +
                            "2. เปิดแสดงแอปที่เคยซ่อนไว้ทั้งหมด (รวมถึงแอประบบเดิม)\n" +
                            "3. ลบเฉพาะแอปเสริมที่ติดตั้งเพิ่ม + ล้างสิทธิ์ Device Owner\n" +
                            "4. สั่งลบ Dhizuku และ JaecooMedia ออกจากจอรถอัตโนมัติ 100%\n\n" +
                            "หลังรับรถจากศูนย์ กด \"🚀 คืนค่าครบชุดจาก .zip\" เพื่อติดตั้งทุกอย่างกลับมาได้ในปุ่มเดียวครับ",
                        "Steps performed:\n" +
                            "1. Back up selected apps + settings & save .zip to phone Downloads\n" +
                            "2. Unhide all hidden system/user apps\n" +
                            "3. Uninstall third-party apps + clear Device Owner\n" +
                            "4. Cleanly remove Dhizuku & JaecooMedia (100% stock)\n\n" +
                            "After service, tap \"🚀 Full Restore from .zip\" to restore everything in one click."
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmFactoryReset = false
                        vm.factoryResetCarToStock()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E))
                ) { Text(tr("ยืนยันคืนรถเดิม", "Confirm Factory Reset"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmFactoryReset = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    if (showConfirmRebootCar) {
        AlertDialog(
            onDismissRequest = { showConfirmRebootCar = false },
            containerColor = Color(0xFF0F172A),
            title = {
                Text(
                    tr("ยืนยันรีสตาร์ทจอรถทันที?", "Confirm Head Unit Reboot?"),
                    color = Color(0xFFF59E0B),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    tr(
                        "จอรถ Jaecoo J5 จะรีบูตใหม่ 1 รอบ (เช่น กรณีหน้า Home ยังไม่โชว์ไอคอน JaecooMedia หลังจากที่ลงแอปเวอร์ชันใหม่) การเชื่อมต่อชั่วคราวจะตัดและกลับมาเมื่อรถบูตเสร็จ",
                        "Your Jaecoo J5 head unit will reboot once (e.g. if the JaecooMedia icon is missing on Home after updating the app). Connection will drop until the screen finishes rebooting."
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmRebootCar = false
                        vm.rebootCarHeadUnit()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF59E0B),
                        contentColor = Color(0xFF1F1400)
                    )
                ) { Text(tr("ยืนยันรีสตาร์ทจอรถ", "Confirm Reboot"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmRebootCar = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF31105E), Color(0xFF0C2D48))))
                .border(1.dp, Color(0x557C3AED), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "JAECOO STUDIO MOBILE v${BuildConfig.VERSION_NAME}",
                        color = Color(0xFF22D3EE),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFFFFDD00), RoundedCornerShape(8.dp))
                                .clickable { showCoffeeDialog = true },
                            color = Color(0x33F59E0B)
                        ) {
                            Text(
                                text = "☕",
                                color = Color(0xFFFFDD00),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFF22D3EE), RoundedCornerShape(8.dp))
                                .clickable { vm.toggleLang() },
                            color = Color(0x3306B6D4)
                        ) {
                            Text(
                                text = "🌐 ${ui.lang.label}",
                                color = Color(0xFF67E8F9),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("ติดตั้ง จัดการ และสำรองรถเข้าศูนย์จากมือถือ", "Install, Manage & Service Backup from Mobile"),
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    tr("ต่อ Hotspot / Wi-Fi วงเดียวกับรถ ไม่ต้องใช้คอมพิวเตอร์หรือสาย USB", "Connect over Hotspot / same Wi-Fi — no PC or USB cable required."),
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp
                )
            }
        }

        // IP Prompt Input + Scan
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = ui.ipInput,
                onValueChange = vm::updateIp,
                label = { Text(tr("IP ของจอรถ (เช่น 192.168.43.100)", "Car Screen IP (e.g. 192.168.43.100)")) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF06B6D4),
                    unfocusedBorderColor = Color(0x33FFFFFF),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = vm::scanWifi,
                    enabled = !ui.isScanning && !ui.isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (ui.isScanning) tr("กำลังสแกน...", "Scanning...") else tr("สแกนหาจอรถ", "Scan Car"))
                }
                Button(
                    onClick = vm::inspectCar,
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("เชื่อมต่อ", "Connect"))
                }
            }

            if (ui.discovered.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ui.discovered.forEach { car ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x2206B6D4))
                                .border(1.dp, Color(0xFF06B6D4), RoundedCornerShape(999.dp))
                                .clickable { vm.selectCar(car.ip) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(car.ip, color = Color(0xFF67E8F9), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Status + Progress
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF111C33))
                .border(1.dp, Color(0x3306B6D4), RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Text(ui.statusText, color = Color(0xFF67E8F9), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            ui.telemetry?.let { tel ->
                Spacer(Modifier.height(4.dp))
                Text(
                    "รุ่น: ${tel.model.ifBlank { "-" }} • SDK ${tel.sdk.ifBlank { "-" }} • JaecooMedia ${tel.jaecooVersion.ifBlank { "-" }} • Owner: ${if (tel.isDirectOwner) "Direct" else "None"}",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }
            ui.progressPct?.let { pct ->
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF06B6D4),
                    trackColor = Color(0xFF0B1220)
                )
                Text("$pct%", color = Color(0xFF22D3EE), fontSize = 11.sp, modifier = Modifier.align(Alignment.End))
            }
        }

        // 3-Tab Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MobileInstallerTab.entries.forEach { tab ->
                val selected = ui.activeTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFF7C3AED) else Color.Transparent)
                        .clickable { vm.selectTab(tab) }
                        .padding(horizontal = 4.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val tabLabel = when (tab) {
                        MobileInstallerTab.INSTALLER -> tr("🚀 ติดตั้ง", "🚀 Install")
                        MobileInstallerTab.SYSTEM_GMAPS -> tr("🗺️ /system", "🗺️ /system")
                        MobileInstallerTab.SERVICE -> tr("🔧 เข้าศูนย์", "🔧 Service")
                        MobileInstallerTab.MEDIA -> "📺 Media"
                    }
                    Text(
                        tabLabel,
                        color = if (selected) Color.White else Color(0xFFCBD5E1),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        when (ui.activeTab) {
            MobileInstallerTab.INSTALLER -> {
                // --- Tab 1: Installer & Provisioner ---
                val heroEnabled = !ui.isBusy && ui.ipInput.isNotBlank()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (heroEnabled) {
                                Brush.horizontalGradient(listOf(Color(0xFF22D3EE), Color(0xFF34D399)))
                            } else {
                                Brush.horizontalGradient(listOf(Color(0xFF1E3A4C), Color(0xFF1A3D37)))
                            }
                        )
                        .border(
                            1.5.dp,
                            if (heroEnabled) Color(0xFFA5F3FC) else Color(0x33FFFFFF),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = heroEnabled) { vm.installAllInOne() }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr(
                            "🚀 ติดตั้ง JaecooMedia + ตั้ง Device Owner ครบชุด",
                            "🚀 Install JaecooMedia + Set Device Owner"
                        ),
                        color = if (heroEnabled) Color(0xFF021824) else Color(0xFF64748B),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = vm::installBundledOnly,
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("ลง JaecooMedia", "Install Media"), fontSize = 12.sp)
                    }
                    Button(
                        onClick = vm::setDeviceOwnerOnly,
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("ตั้ง Device Owner", "Set Owner"), fontSize = 12.sp)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("เลือกไฟล์ .apk อื่น", "Pick Other .apk"), fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = vm::downloadBackupToPhone,
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("โหลด .zip ลงมือถือ", "Save .zip to Phone"), fontSize = 12.sp)
                    }
                }

                OutlinedButton(
                    onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("อัปโหลดไฟล์สำรอง .zip จากมือถือคืนค่ารถ", "Upload Backup .zip to Restore Car"))
                }

                // Utility Card (matching JaecooStudio Desktop Utility)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("UTILITY", color = Color(0xFF22D3EE), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        tr("สั่งเปิดแอป / หน้าโฮม / Wi-Fi รถ", "Launch App / Car Home / Wi-Fi"),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "สั่งเปิดแอป JaecooMedia กลับหน้าโฮม เปิดหน้าเลือก Wi-Fi หรือรีสตาร์ทจอรถทันที",
                            "Open JaecooMedia, return Home, open Wi-Fi picker, or reboot the car screen"
                        ),
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = vm::openCarApp,
                            enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr("▶ เปิดแอป", "▶ Open App"), fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = vm::goCarHome,
                            enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr("🏠 โฮมรถ", "🏠 Home"), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    Button(
                        onClick = vm::openCarWifiSettings,
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF06B6D4),
                            contentColor = Color(0xFF031525)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr("📶 เปิดหน้าเลือก Wi-Fi บนรถ", "📶 Open Car Wi-Fi Settings"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = vm::openCarSystemSettings,
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr("⚙️ เปิดหน้า System บนรถ", "⚙️ Open Car System Settings"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8)
                        )
                    }
                    Button(
                        onClick = { showConfirmRebootCar = true },
                        enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFF59E0B),
                            contentColor = Color(0xFF1F1400)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            tr("⚡ รีสตาร์ทจอรถ", "⚡ Reboot Head Unit"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            MobileInstallerTab.SYSTEM_GMAPS -> {
                SystemGmapsTabContent(
                    ui = ui,
                    vm = vm,
                    onPickApkSlot = { slot ->
                        pendingSysSlot = slot
                        sysApkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                    }
                )
            }
            MobileInstallerTab.SERVICE -> {
                // --- Tab 2: Service Center (เข้าศูนย์) ---
                ServiceCenterTabContent(
                    ui = ui,
                    vm = vm,
                    onPickFullRestoreZip = { fullRestoreZipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    onPickUploadZip = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    onAskUninstallSelected = { showConfirmUninstallSelected = true },
                    onAskFactoryReset = { showConfirmFactoryReset = true },
                    onAskUninstallSingle = { pendingUninstallApp = it }
                )
            }
            MobileInstallerTab.MEDIA -> {
                // --- Tab 3: M3U / Media Deck ---
                MediaDeckTabContent(
                    ui = ui,
                    vm = vm,
                    onPickM3uFile = { name ->
                        pendingM3uImportName = name
                        m3uFilePicker.launch(arrayOf("*/*"))
                    }
                )
            }
        }

        // Execution Logs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF030712))
                .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text("CONSOLE LOGS", color = Color(0xFF64748B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                ui.logs.joinToString("\n"),
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun ServiceCenterTabContent(
    ui: InstallerUiState,
    vm: InstallerViewModel,
    onPickFullRestoreZip: () -> Unit,
    onPickUploadZip: () -> Unit,
    onAskUninstallSelected: () -> Unit,
    onAskFactoryReset: () -> Unit,
    onAskUninstallSingle: (MobileSvcAppItem) -> Unit
) {
    val ipOk = ui.ipInput.isNotBlank()
    val httpOk = ui.telemetry?.httpOpen == true
    val adbOk = ui.telemetry?.adbOpen == true

    // Header + Refresh
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Service Center Vault", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(tr("สำรอง .zip ลงมือถือ ซ่อน/ลบก่อนเข้าศูนย์ และคืนค่า 100%", "Back up .zip to phone, hide/remove for service & restore 100%"), color = Color(0xFF94A3B8), fontSize = 11.5.sp)
        }
        OutlinedButton(
            onClick = vm::refreshServiceStatus,
            enabled = ipOk && !ui.svcBusy,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(tr("🔄 รีเฟรช", "🔄 Refresh"), fontSize = 12.sp)
        }
    }

    // Live transfer / Service progress card
    if (ui.transferText != null || (ui.svcBusy && ui.svcProgressText != null)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF102A3D))
                .border(1.dp, Color(0xFF06B6D4), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                ui.transferText ?: ui.svcProgressText.orEmpty(),
                color = Color(0xFF67E8F9),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            ui.transferPercent?.let { pct ->
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF06B6D4),
                    trackColor = Color(0xFF0B1220)
                )
            }
        }
    }

    // Status or Error Banner
    if (!ui.svcBusy && (ui.svcErrorMsg != null || ui.svcStatusMsg != null)) {
        val isErr = ui.svcErrorMsg != null
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isErr) Color(0xFF3B0D18) else Color(0xFF0E3A24))
                .border(1.dp, if (isErr) Color(0xFFF43F5E) else Color(0xFF10B981), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                ui.svcErrorMsg ?: ui.svcStatusMsg.orEmpty(),
                color = if (isErr) Color(0xFFFDA4AF) else Color(0xFF86EFAC),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    // Card 1: Export Backup
    ServiceSectionCard(title = tr("1. สำรองแอปที่เลือก (.zip)", "1. Back Up Selected Apps (.zip)"), kicker = "EXPORT BACKUP") {
        val latestDesc = if (ui.svcLatestBackupName.isNotBlank()) {
            val mb = String.format(Locale.US, "%.1f", ui.svcLatestBackupSizeBytes / (1024.0 * 1024.0))
            tr("ล่าสุดบนรถ: ${ui.svcLatestBackupName} (${ui.svcLatestBackupCount} แอป • $mb MB)", "Latest on car: ${ui.svcLatestBackupName} (${ui.svcLatestBackupCount} apps • $mb MB)")
        } else {
            tr("ยังไม่มีไฟล์สำรองบนรถ (หรือยังไม่เชื่อมต่อ :8088)", "No backup file on car yet (or :8088 offline)")
        }
        Text(latestDesc, color = Color(0xFF94A3B8), fontSize = 11.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = vm::triggerServiceBackup,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                modifier = Modifier.weight(1f)
            ) { Text(tr("📦 สำรองบนรถ", "📦 Backup on Car"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
            Button(
                onClick = vm::downloadBackupToPhone,
                enabled = httpOk && ui.svcLatestBackupName.isNotBlank() && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                modifier = Modifier.weight(1f)
            ) { Text(tr("⬇ โหลด .zip ลงมือถือ", "⬇ Save .zip to Phone"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
    }

    // Card 2: Clean / Factory Reset before Dealer Service
    ServiceSectionCard(title = tr("2. เตรียมรถเข้าศูนย์", "2. Prepare Car for Service"), kicker = "CLEAN BEFORE SERVICE") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = ipOk) { vm.setSvcAutoBackup(!ui.svcAutoBackup) }
        ) {
            Checkbox(
                checked = ui.svcAutoBackup,
                onCheckedChange = vm::setSvcAutoBackup,
                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF06B6D4))
            )
            Text(tr("สำรองไฟล์ .zip อัตโนมัติก่อนซ่อน/ลบ/คืนรถเดิม", "Auto-backup .zip before hiding/removing/resetting"), color = Color(0xFFCBD5E1), fontSize = 12.sp)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = ipOk) { vm.setSvcCleanSystemMod(!ui.svcCleanSystemMod) }
        ) {
            Checkbox(
                checked = ui.svcCleanSystemMod,
                onCheckedChange = vm::setSvcCleanSystemMod,
                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF06B6D4))
            )
            Text(tr("ล้างไฟล์ System WebView / microG (/system) ด้วย (ถ้ามี)", "Also clean System WebView / microG in /system (if present)"), color = Color(0xFFCBD5E1), fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { vm.cleanForService("hide") },
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text(tr("👁 ซ่อนแอป (${ui.svcSelectedPkgs.size})", "👁 Hide (${ui.svcSelectedPkgs.size})"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
            Button(
                onClick = onAskUninstallSelected,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E)),
                modifier = Modifier.weight(1f)
            ) { Text(tr("🗑 ลบแอป (${ui.svcSelectedPkgs.size})", "🗑 Uninstall (${ui.svcSelectedPkgs.size})"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
        Button(
            onClick = onAskFactoryReset,
            enabled = (httpOk || adbOk) && !ui.svcBusy && !ui.isBusy,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF991B1B),
                contentColor = Color.White,
                disabledContainerColor = Color(0x55991B1B),
                disabledContentColor = Color(0xAAFFFFFF)
            ),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                tr(
                    "🔄 คืนรถเดิม 100% (โหลด .zip + ลบทุกแอปเสริม + JaecooMedia + Dhizuku)",
                    "🔄 Restore 100% Factory Stock (Save .zip + Remove Apps + JaecooMedia + Dhizuku)"
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )
        }
    }

    // Card 3: Restore After Service
    ServiceSectionCard(title = tr("3. คืนค่ากลับหลังรับรถจากศูนย์", "3. Restore All After Service"), kicker = "RESTORE AFTER SERVICE") {
        Button(
            onClick = onPickFullRestoreZip,
            enabled = ipOk && !ui.svcBusy && !ui.isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                tr(
                    "🚀 คืนค่าครบชุดจาก .zip (ลง JaecooMedia + ตั้ง Owner + กู้ทุกแอป)",
                    "🚀 Full Restore from .zip (Install JaecooMedia + Set Owner + Restore Apps)"
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = vm::restoreHiddenApps,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text(tr("👁 เลิกซ่อนแอป", "👁 Unhide Apps"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = vm::restoreLocalBackup,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text(tr("♻ กู้จากไฟล์ในรถ", "♻ Restore Latest"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
        OutlinedButton(
            onClick = onPickUploadZip,
            enabled = httpOk && !ui.svcBusy && !ui.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(tr("📤 อัปโหลดไฟล์ .zip จากมือถือ (กรณีมี JaecooMedia อยู่แล้ว)", "📤 Upload .zip from Phone (if JaecooMedia already installed)"), fontSize = 12.sp) }
    }

    // Card 4: Installed User Apps Checklist
    ServiceSectionCard(title = tr("รายการแอปเสริมบนจอรถ (${ui.svcApps.size})", "Installed Apps on Head Unit (${ui.svcApps.size})"), kicker = "INSTALLED APPS") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { vm.selectAllSvc(true) },
                enabled = ui.svcApps.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text(tr("เลือกทั้งหมด", "Select All"), fontSize = 11.5.sp) }
            OutlinedButton(
                onClick = { vm.selectAllSvc(false) },
                enabled = ui.svcApps.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text(tr("ล้างที่เลือก", "Clear"), fontSize = 11.5.sp) }
        }

        if (ui.svcApps.isEmpty()) {
            Text(
                if (httpOk) tr("ไม่พบรายชื่อแอป หรือกำลังโหลด...", "No apps found or loading...") else tr("กรุณาเชื่อมต่อจอรถ (WIFI :8088) ก่อนเพื่อดูรายการแอป", "Connect to car (WIFI :8088) first to load app list."),
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.svcApps.forEach { app ->
                    val checked = app.packageName in ui.svcSelectedPkgs
                    val isJaecoo = app.packageName == "com.jaecoo.media"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF162038))
                            .border(
                                1.dp,
                                if (app.isHidden) Color(0x66F59E0B) else if (isJaecoo) Color(0x557C3AED) else Color(0x1EFFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { vm.toggleSvcPackage(app.packageName) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { vm.toggleSvcPackage(app.packageName) },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF06B6D4))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    app.label,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.isHidden) {
                                    Text(tr("ซ่อนอยู่", "Hidden"), color = Color(0xFFFBBF24), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                "${app.packageName} • ${String.format(Locale.US, "%.1f", app.sizeMb)} MB",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isJaecoo) {
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(
                                onClick = { vm.forceStopCarApp(app) },
                                enabled = !ui.svcBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text(tr("ปิด", "Stop"), fontSize = 11.sp) }
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(
                                onClick = { onAskUninstallSingle(app) },
                                enabled = !ui.svcBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text(tr("ลบ", "Del"), color = Color(0xFFFDA4AF), fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceSectionCard(
    title: String,
    kicker: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(kicker, color = Color(0xFF06B6D4), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(title, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

private fun generateInstallerQrBitmap(content: String, sizePx: Int = 380): Bitmap? {
    return runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaDeckTabContent(
    ui: InstallerUiState,
    vm: InstallerViewModel,
    onPickM3uFile: (String) -> Unit
) {
    val httpOk = ui.telemetry?.httpOpen == true
    val ipOk = ui.ipInput.isNotBlank()

    var m3uName by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var editingProfile by remember { mutableStateOf<MobileM3uProfileItem?>(null) }
    var editName by remember { mutableStateOf("") }
    var editLocation by remember { mutableStateOf("") }
    var pendingDeleteProfile by remember { mutableStateOf<MobileM3uProfileItem?>(null) }

    editingProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { editingProfile = null },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("แก้ไขโปรไฟล์ M3U", "Edit M3U Profile"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text(tr("ชื่อโปรไฟล์", "Profile Name")) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF06B6D4),
                            unfocusedBorderColor = Color(0x33FFFFFF),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!target.isLocalFile) {
                        OutlinedTextField(
                            value = editLocation,
                            onValueChange = { editLocation = it },
                            label = { Text(tr("ลิงก์ .m3u / .m3u8", ".m3u / .m3u8 URL")) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF06B6D4),
                                unfocusedBorderColor = Color(0x33FFFFFF),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            tr(
                                "หากเปลี่ยนลิงก์ URL ระบบจะดาวน์โหลดรายการช่องใหม่ให้อัตโนมัติ",
                                "Changing URL automatically reloads the playlist channels."
                            ),
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        )
                    } else if (target.location.isNotBlank()) {
                        Text(
                            tr("โปรไฟล์ไฟล์ในเครื่อง: ${target.location}", "Local file: ${target.location}"),
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nextLoc = if (target.isLocalFile) target.location else editLocation
                        editingProfile = null
                        vm.updateM3uProfile(target.id, editName, nextLoc)
                    },
                    enabled = editName.isNotBlank() && (target.isLocalFile || editLocation.isNotBlank()),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4))
                ) { Text(tr("บันทึกการแก้ไข", "Save Changes"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editingProfile = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    pendingDeleteProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProfile = null },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("ลบโปรไฟล์ M3U?", "Delete M3U Profile?"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(tr("ต้องการลบโปรไฟล์ \"${target.name}\" ออกจากรถหรือไม่?", "Delete profile \"${target.name}\" from car?"), color = Color(0xFFCBD5E1), fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteProfile = null
                        vm.deleteM3uProfile(target.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E))
                ) { Text(tr("ยืนยันลบ", "Delete"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteProfile = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    // Header + Refresh
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Media & M3U Deck", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(tr("ควบคุมการเล่นและจัดการ M3U บนจอรถผ่าน Wi-Fi", "Control car playback & M3U playlists over Wi-Fi"), color = Color(0xFF94A3B8), fontSize = 11.5.sp)
        }
        OutlinedButton(
            onClick = vm::refreshMediaState,
            enabled = ipOk && !ui.isBusy,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(tr("🔄 รีเฟรช", "🔄 Refresh"), fontSize = 12.sp)
        }
    }

    // Status or Error Banner
    if (ui.mediaErrorMsg != null || ui.mediaStatusMsg != null) {
        val isErr = ui.mediaErrorMsg != null
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isErr) Color(0xFF3B0D18) else Color(0xFF0E3A24))
                .border(1.dp, if (isErr) Color(0xFFF43F5E) else Color(0xFF10B981), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                ui.mediaErrorMsg ?: ui.mediaStatusMsg.orEmpty(),
                color = if (isErr) Color(0xFFFDA4AF) else Color(0xFF86EFAC),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    // Card 1: Playback Controls
    ServiceSectionCard(title = ui.nowTitle, kicker = "PLAYBACK CONTROLS") {
        Text(ui.nowSubtitle, color = Color(0xFF94A3B8), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { vm.carMediaPost("/api/player/seek", JSONObject().put("deltaMs", -10000)) },
                enabled = httpOk,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(tr("-10วิ", "-10s"), fontSize = 12.sp) }
            Button(
                onClick = { vm.carMediaPost("/api/player/toggle") },
                enabled = httpOk,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) { Text(tr("⏯ เล่น/หยุด", "⏯ Play/Pause"), fontSize = 12.sp) }
            OutlinedButton(
                onClick = { vm.carMediaPost("/api/player/seek", JSONObject().put("deltaMs", 10000)) },
                enabled = httpOk,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(tr("+10วิ", "+10s"), fontSize = 12.sp) }
            Button(
                onClick = { vm.carMediaPost("/api/player/popup") },
                enabled = httpOk,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) { Text("Popup", fontSize = 12.sp) }
            Button(
                onClick = { vm.carMediaPost("/api/player/stop") },
                enabled = httpOk,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(tr("ปิด", "Stop"), fontSize = 12.sp) }
        }
    }

    // Card 2: M3U Playlist Injector
    ServiceSectionCard(title = tr("เพิ่มลิงก์หรือไฟล์ M3U ให้รถ", "Add M3U URL or File to Car"), kicker = "M3U PLAYLIST INJECTOR") {
        OutlinedTextField(
            value = m3uName,
            onValueChange = { m3uName = it },
            enabled = httpOk && !ui.isBusy,
            label = { Text(tr("ชื่อโปรไฟล์ (เช่น ทีวีไทย)", "Profile Name (e.g. Live TV)")) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF06B6D4),
                unfocusedBorderColor = Color(0x33FFFFFF),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = m3uUrl,
            onValueChange = { m3uUrl = it },
            enabled = httpOk && !ui.isBusy,
            label = { Text(tr("ลิงก์ .m3u / .m3u8", ".m3u / .m3u8 URL")) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF06B6D4),
                unfocusedBorderColor = Color(0x33FFFFFF),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { vm.pushM3uProfile(m3uName, m3uUrl) },
                enabled = httpOk && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                modifier = Modifier.weight(1f)
            ) { Text(tr("+ เพิ่มลิงก์ M3U", "+ Add M3U URL"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = { onPickM3uFile(m3uName) },
                enabled = httpOk && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text(tr("📂 นำเข้าไฟล์ .m3u", "📂 Import .m3u"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
    }

    // Card 3: Existing M3U Profiles on Car
    ServiceSectionCard(
        title = tr("โปรไฟล์ M3U ที่มีอยู่บนรถ (${ui.m3uProfiles.size} โปรไฟล์)", "Saved M3U Profiles on Car (${ui.m3uProfiles.size})"),
        kicker = "EXISTING M3U PROFILES ON CAR"
    ) {
        when {
            !httpOk -> {
                Text(
                    tr("กรุณาเชื่อมต่อจอรถ (WIFI :8088) ก่อนเพื่อดูและจัดการโปรไฟล์ M3U", "Connect to car (WIFI :8088) first to manage M3U profiles."),
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
            }
            ui.m3uProfiles.isEmpty() -> {
                Text(
                    tr("ยังไม่มีโปรไฟล์ M3U ใน JaecooMedia บนรถ", "No M3U profiles saved in JaecooMedia yet."),
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.m3uProfiles.forEach { prof ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF162038))
                                .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "📺 ${prof.name}",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    tr("${prof.channelCount} ช่อง", "${prof.channelCount} ch"),
                                    color = Color(0xFF67E8F9),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (prof.isLocalFile) tr("ไฟล์", "File") else "URL",
                                    color = Color(0xFFC4B5FD),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (prof.location.isNotBlank()) {
                                Text(
                                    prof.location,
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        editName = prof.name
                                        editLocation = prof.location
                                        editingProfile = prof
                                    },
                                    enabled = !ui.isBusy,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text(tr("✏ แก้ไข", "✏ Edit"), color = Color(0xFF67E8F9), fontSize = 11.5.sp) }
                                if (!prof.isLocalFile) {
                                    OutlinedButton(
                                        onClick = { vm.refreshM3uProfile(prof.id) },
                                        enabled = !ui.isBusy,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(tr("🔄 อัปเดต", "🔄 Refresh"), fontSize = 11.5.sp) }
                                }
                                OutlinedButton(
                                    onClick = { pendingDeleteProfile = prof },
                                    enabled = !ui.isBusy,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text(tr("🗑 ลบ", "🗑 Del"), color = Color(0xFFFDA4AF), fontSize = 11.5.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemGmapsTabContent(
    ui: InstallerUiState,
    vm: InstallerViewModel,
    onPickApkSlot: (String) -> Unit
) {
    val adbOk = ui.telemetry?.adbOpen == true && ui.ipInput.isNotBlank()
    val st = ui.sysModStatus
    var showRestoreConfirm by remember { mutableStateOf(false) }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = Color(0xFF0F172A),
            title = { Text(tr("ถอนการติดตั้ง & คืนค่า /system เดิม?", "Remove & Restore /system?"), color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "ระบบจะลบเฉพาะไฟล์ที่แท็บนี้เพิ่มเข้าไปใน /system (JaecooWebView, JaecooMicroGCore, JaecooMicroGProxy, permissions xml) และถอน Google Maps ออก",
                        "Removes only files added to /system by this tab and uninstalls Google Maps."
                    ),
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirm = false
                        vm.restoreSystemGoogleMapsSuite(ui.sysRebootAfter)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E))
                ) { Text(tr("ยืนยันถอน", "Confirm"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text(tr("ยกเลิก", "Cancel")) }
            }
        )
    }

    ServiceSectionCard(title = tr("ทางเลือกเสริม: Google Maps ตัวจริง (/system)", "Optional: Real Google Maps (/system Mod)"), kicker = "SYSTEM PARTITION NOTICE") {
        Text(
            tr(
                "• แท็บนี้จะแก้พาร์ทิชัน /system (ใช้ adb root + adb remount) เพื่อลง System WebView + microG + Google Maps ตัวจริง (แนวทางเดียวกับ japp.cloud)\n" +
                    "• หากไม่อยากแตะไฟล์ระบบ ให้ใช้ JaecooGMaps ในแท็บติดตั้งแทน\n" +
                    "• ก่อนเข้าศูนย์สามารถกดถอนจากแท็บนี้ หรือกด 'คืนรถเดิม 100%' ในแท็บเข้าศูนย์ได้เลย",
                "• Modifies /system (adb root + adb remount) for System WebView + microG + real Google Maps.\n" +
                    "• For zero system changes, use JaecooGMaps in the Install tab.\n" +
                    "• Before service, restore here or via 'Restore 100% Factory Stock' in the Service tab."
            ),
            color = Color(0xFFFDE68A),
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
    }

    if (ui.sysModMsg != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (ui.sysModIsError) Color(0x33F43F5E) else Color(0x3310B981))
                .border(1.dp, if (ui.sysModIsError) Color(0xFFF43F5E) else Color(0xFF10B981), RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Text(
                ui.sysModMsg,
                color = if (ui.sysModIsError) Color(0xFFFDA4AF) else Color(0xFF6EE7B7),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    ServiceSectionCard(title = tr("1. ตรวจสอบสิทธิ์ Root & /system", "1. Check Root & /system Capability"), kicker = "SYSTEM CHECK") {
        if (st != null) {
            Text("ADB Root: " + if (st.rootReady) "✅ ผ่าน (uid=0)" else "❌ ไม่ผ่าน", color = if (st.rootReady) Color(0xFF6EE7B7) else Color(0xFFFDA4AF), fontSize = 12.sp)
            Text("/system RW: " + if (st.systemWritable) "✅ เขียนได้ (ว่าง ${st.systemFreeSpace})" else "❌ Read-Only (verity=${st.verityMode})", color = if (st.systemWritable) Color(0xFF6EE7B7) else Color(0xFFFBBF24), fontSize = 12.sp)
            Text("WebView Feature: " + if (st.webviewFeaturePresent) "✅ เปิดแล้ว" else "⚪ ยังไม่เปิด", color = Color(0xFFCBD5E1), fontSize = 12.sp)
            Text("System Mod: " + if (st.modInstalled) "🛠️ ติดตั้งอยู่ (${st.installedPaths.size} รายการ)" else "⚪ ยังไม่ติดตั้ง", color = if (st.modInstalled) Color(0xFF22D3EE) else Color(0xFF94A3B8), fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = vm::checkSystemModCapability,
                enabled = adbOk && !ui.sysModBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4)),
                modifier = Modifier.weight(1f)
            ) { Text(tr("🔍 เช็คสิทธิ์", "🔍 Check"), fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = vm::disableVerityAndReboot,
                enabled = adbOk && !ui.sysModBusy,
                modifier = Modifier.weight(1f)
            ) { Text(tr("ปลด Verity + รีบูต", "Disable Verity"), fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
        }
    }

    ServiceSectionCard(title = tr("2. เลือกไฟล์ .apk & ติดตั้งลง /system", "2. Pick .apk Files & Install"), kicker = "INSTALL SUITE") {
        MobileSysModApkRow(tr("WebView (.apk)", "WebView (.apk)"), ui.sysWebViewUri != null, { onPickApkSlot("webview") }, { vm.setSysWebViewUri(null) })
        MobileSysModApkRow(tr("microG Services (.apk)", "microG Services (.apk)"), ui.sysMicroGCoreUri != null, { onPickApkSlot("microg_core") }, { vm.setSysMicroGCoreUri(null) })
        MobileSysModApkRow(tr("microG Companion (.apk) [เสริม]", "microG Companion (.apk) [Opt]"), ui.sysMicroGProxyUri != null, { onPickApkSlot("microg_proxy") }, { vm.setSysMicroGProxyUri(null) })
        MobileSysModApkRow(tr("Google Maps (.apk) [เสริม]", "Google Maps (.apk) [Opt]"), ui.sysGmapsUri != null, { onPickApkSlot("gmaps") }, { vm.setSysGmapsUri(null) })

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { vm.setSysRebootAfter(!ui.sysRebootAfter) }) {
            Checkbox(checked = ui.sysRebootAfter, onCheckedChange = vm::setSysRebootAfter, colors = CheckboxDefaults.colors(checkedColor = Color(0xFF06B6D4)))
            Text(tr("รีสตาร์ทจอรถอัตโนมัติหลังทำรายการ", "Auto-reboot head unit after action"), color = Color(0xFFCBD5E1), fontSize = 12.sp)
        }
        Button(
            onClick = vm::installSystemGoogleMapsSuite,
            enabled = adbOk && !ui.sysModBusy && (ui.sysWebViewUri != null || ui.sysMicroGCoreUri != null || ui.sysMicroGProxyUri != null || ui.sysGmapsUri != null),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (ui.sysModBusy) tr("⏳ กำลังดำเนินการ...", "⏳ Working...")
                else tr("🚀 ติดตั้งลง /system (WebView + microG + Maps)", "🚀 Install to /system"),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }

    ServiceSectionCard(title = tr("3. ถอนการติดตั้ง & คืนค่า /system เดิม", "3. Uninstall & Restore /system"), kicker = "RESTORE STOCK") {
        Button(
            onClick = { showRestoreConfirm = true },
            enabled = adbOk && !ui.sysModBusy,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(tr("🧹 ถอนการติดตั้ง & คืนค่า /system เดิม", "🧹 Uninstall & Restore /system"), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MobileSysModApkRow(
    label: String,
    selected: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (selected) "✅ เลือกไฟล์แล้ว" else "ยังไม่ได้เลือก",
                color = if (selected) Color(0xFF22D3EE) else Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
        OutlinedButton(onClick = onPick, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Text("เลือกไฟล์", fontSize = 11.5.sp)
        }
        if (selected) {
            OutlinedButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Text("ล้าง", color = Color(0xFFFDA4AF), fontSize = 11.5.sp)
            }
        }
    }
}
