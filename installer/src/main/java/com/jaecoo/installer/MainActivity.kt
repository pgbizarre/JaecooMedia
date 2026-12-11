package com.jaecoo.installer

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import java.util.Locale

enum class MobileInstallerTab(val label: String) {
    INSTALLER("🚀 ติดตั้ง / จัดการ"),
    SERVICE("🔧 เข้าศูนย์")
}

data class InstallerUiState(
    val activeTab: MobileInstallerTab = MobileInstallerTab.INSTALLER,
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
    val transferText: String? = null
)

class InstallerViewModel(private val context: Context) : ViewModel() {
    private val prefs = context.getSharedPreferences("installer_prefs", Context.MODE_PRIVATE)
    private val client = CarProvisionClient(context.applicationContext)
    private var svcPollJob: Job? = null

    private val _ui = MutableStateFlow(
        InstallerUiState(ipInput = prefs.getString("last_ip", "").orEmpty())
    )
    val ui: StateFlow<InstallerUiState> = _ui.asStateFlow()

    fun selectTab(tab: MobileInstallerTab) {
        _ui.update { it.copy(activeTab = tab) }
        if (tab == MobileInstallerTab.SERVICE && _ui.value.telemetry?.httpOpen == true) {
            refreshServiceStatus()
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

            // 4) Re-probe car after reset
            val telAfter = client.inspectCar(ip)
            val allClean = adbResult.failedPkgs.isEmpty() && (!telAfter.httpOpen || adbResult.jaecooRemoved)

            val doneMsg = if (allClean) {
                buildString {
                    append("คืนรถเดิม 100% เรียบร้อยแล้ว!")
                    if (adbResult.removedPkgs.isNotEmpty()) append(" • ลบแอปเสริม ${adbResult.removedPkgs.size} แอป")
                    if (adbResult.dhizukuRemoved) append(" • ลบ Dhizuku")
                    if (adbResult.jaecooRemoved) append(" • ลบ JaecooMedia")
                    if (savedPhonePath.isNotBlank()) append(" • เก็บ .zip ไว้ที่ $savedPhonePath")
                }
            } else null

            val errMsg = if (doneMsg == null) {
                buildString {
                    append("ดำเนินการยังไม่สมบูรณ์: ")
                    if (adbResult.failedPkgs.isNotEmpty()) {
                        append("ลบไม่สำเร็จ (${adbResult.failedPkgs.joinToString(", ")})")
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

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.installPickedApk(uri)
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.uploadBackupZip(uri)
    }
    val fullRestoreZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.fullRestoreFromZipAfterService(uri)
    }

    var showConfirmUninstallSelected by remember { mutableStateOf(false) }
    var showConfirmFactoryReset by remember { mutableStateOf(false) }
    var pendingUninstallApp by remember { mutableStateOf<MobileSvcAppItem?>(null) }

    if (showConfirmUninstallSelected) {
        AlertDialog(
            onDismissRequest = { showConfirmUninstallSelected = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("ยืนยันลบแอปเสริมที่เลือก?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "ระบบจะสำรองไฟล์ .zip ลงบนรถก่อน (ถ้าเปิด Auto-Backup) แล้วถอนการติดตั้งแอปที่เลือก ${ui.svcSelectedPkgs.size} แอป",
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
                ) { Text("ยืนยันลบแอป", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUninstallSelected = false }) {
                    Text("ยกเลิก", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    pendingUninstallApp?.let { targetApp ->
        AlertDialog(
            onDismissRequest = { pendingUninstallApp = null },
            containerColor = Color(0xFF0F172A),
            title = { Text("ยืนยันลบแอปนี้?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "ต้องการถอนการติดตั้ง ${targetApp.label}\n(${targetApp.packageName}) ออกจากจอรถหรือไม่?",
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
                ) { Text("ลบแอปนี้", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstallApp = null }) {
                    Text("ยกเลิก", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    if (showConfirmFactoryReset) {
        AlertDialog(
            onDismissRequest = { showConfirmFactoryReset = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("ยืนยันคืนรถเดิม 100% ก่อนเข้าศูนย์?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "ระบบจะดำเนินการตามลำดับ:\n" +
                        "1. สำรองแอปที่เลือก + ตั้งค่าทั้งหมด แล้วโหลดไฟล์ .zip เก็บลงมือถือ (โฟลเดอร์ Downloads)\n" +
                        "2. เปิดแสดงแอปที่เคยซ่อนไว้ทั้งหมด (รวมถึงแอประบบเดิม)\n" +
                        "3. ลบเฉพาะแอปเสริมที่ติดตั้งเพิ่ม + ล้างสิทธิ์ Device Owner\n" +
                        "4. สั่งลบ Dhizuku และ JaecooMedia ออกจากจอรถอัตโนมัติ 100%\n\n" +
                        "หลังรับรถจากศูนย์ กด \"🚀 คืนค่าครบชุดจาก .zip\" เพื่อติดตั้งทุกอย่างกลับมาได้ในปุ่มเดียวครับ",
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
                ) { Text("ยืนยันคืนรถเดิม", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmFactoryReset = false }) {
                    Text("ยกเลิก", color = Color(0xFF94A3B8))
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
                Text(
                    "JAECOO STUDIO MOBILE v${BuildConfig.VERSION_NAME}",
                    color = Color(0xFF22D3EE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "ติดตั้ง จัดการ และสำรองรถเข้าศูนย์จากมือถือ",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "ต่อ Hotspot / Wi-Fi วงเดียวกับรถ ไม่ต้องใช้คอมพิวเตอร์หรือสาย USB",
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
                label = { Text("IP ของจอรถ (เช่น 192.168.43.100)") },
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
                    Text(if (ui.isScanning) "กำลังสแกน..." else "สแกนหาจอรถ")
                }
                Button(
                    onClick = vm::inspectCar,
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("เชื่อมต่อ")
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

        // 2-Tab Switcher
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
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        tab.label,
                        color = if (selected) Color.White else Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (ui.activeTab == MobileInstallerTab.INSTALLER) {
            // --- Tab 1: Installer & Provisioner ---
            Button(
                onClick = vm::installAllInOne,
                enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ติดตั้ง JaecooMedia + ตั้ง Device Owner ครบชุด", fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = vm::installBundledOnly,
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ลง JaecooMedia", fontSize = 12.sp)
                }
                Button(
                    onClick = vm::setDeviceOwnerOnly,
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ตั้ง Device Owner", fontSize = 12.sp)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("เลือกไฟล์ .apk อื่น", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = vm::downloadBackupToPhone,
                    enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("โหลด .zip ลงมือถือ", fontSize = 12.sp)
                }
            }

            OutlinedButton(
                onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                enabled = !ui.isBusy && ui.ipInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("อัปโหลดไฟล์สำรอง .zip จากมือถือคืนค่ารถ")
            }
        } else {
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
            Text("สำรอง .zip ลงมือถือ ซ่อน/ลบก่อนเข้าศูนย์ และคืนค่า 100%", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
        }
        OutlinedButton(
            onClick = vm::refreshServiceStatus,
            enabled = ipOk && !ui.svcBusy,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("🔄 รีเฟรช", fontSize = 12.sp)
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
    ServiceSectionCard(title = "1. สำรองแอปที่เลือก (.zip)", kicker = "EXPORT BACKUP") {
        val latestDesc = if (ui.svcLatestBackupName.isNotBlank()) {
            val mb = String.format(Locale.US, "%.1f", ui.svcLatestBackupSizeBytes / (1024.0 * 1024.0))
            "ล่าสุดบนรถ: ${ui.svcLatestBackupName} (${ui.svcLatestBackupCount} แอป • $mb MB)"
        } else {
            "ยังไม่มีไฟล์สำรองบนรถ (หรือยังไม่เชื่อมต่อ :8088)"
        }
        Text(latestDesc, color = Color(0xFF94A3B8), fontSize = 11.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = vm::triggerServiceBackup,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                modifier = Modifier.weight(1f)
            ) { Text("📦 สำรองบนรถ", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            Button(
                onClick = vm::downloadBackupToPhone,
                enabled = httpOk && ui.svcLatestBackupName.isNotBlank() && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                modifier = Modifier.weight(1f)
            ) { Text("⬇ โหลด .zip ลงมือถือ", fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
    }

    // Card 2: Clean / Factory Reset before Dealer Service
    ServiceSectionCard(title = "2. เตรียมรถเข้าศูนย์", kicker = "CLEAN BEFORE SERVICE") {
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
            Text("สำรองไฟล์ .zip อัตโนมัติก่อนซ่อน/ลบ/คืนรถเดิม", color = Color(0xFFCBD5E1), fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { vm.cleanForService("hide") },
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text("👁 ซ่อนแอป (${ui.svcSelectedPkgs.size})", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            Button(
                onClick = onAskUninstallSelected,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF43F5E)),
                modifier = Modifier.weight(1f)
            ) { Text("🗑 ลบแอป (${ui.svcSelectedPkgs.size})", fontSize = 12.sp, maxLines = 1, softWrap = false) }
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
                "🔄 คืนรถเดิม 100% (โหลด .zip + ลบทุกแอปเสริม + JaecooMedia + Dhizuku)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )
        }
    }

    // Card 3: Restore After Service
    ServiceSectionCard(title = "3. คืนค่ากลับหลังรับรถจากศูนย์", kicker = "RESTORE AFTER SERVICE") {
        Button(
            onClick = onPickFullRestoreZip,
            enabled = ipOk && !ui.svcBusy && !ui.isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                "🚀 คืนค่าครบชุดจาก .zip (ลง JaecooMedia + ตั้ง Owner + กู้ทุกแอป)",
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
            ) { Text("👁 เลิกซ่อนแอป", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = vm::restoreLocalBackup,
                enabled = httpOk && !ui.svcBusy && !ui.isBusy,
                modifier = Modifier.weight(1f)
            ) { Text("♻ กู้จากไฟล์ในรถ", fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
        OutlinedButton(
            onClick = onPickUploadZip,
            enabled = httpOk && !ui.svcBusy && !ui.isBusy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("📤 อัปโหลดไฟล์ .zip จากมือถือ (กรณีมี JaecooMedia อยู่แล้ว)", fontSize = 12.sp) }
    }

    // Card 4: Installed User Apps Checklist
    ServiceSectionCard(title = "รายการแอปเสริมบนจอรถ (${ui.svcApps.size})", kicker = "INSTALLED APPS") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { vm.selectAllSvc(true) },
                enabled = ui.svcApps.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("เลือกทั้งหมด", fontSize = 11.5.sp) }
            OutlinedButton(
                onClick = { vm.selectAllSvc(false) },
                enabled = ui.svcApps.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("ล้างที่เลือก", fontSize = 11.5.sp) }
        }

        if (ui.svcApps.isEmpty()) {
            Text(
                if (httpOk) "ไม่พบรายชื่อแอป หรือกำลังโหลด..." else "กรุณาเชื่อมต่อจอรถ (WIFI :8088) ก่อนเพื่อดูรายการแอป",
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
                                    Text("ซ่อนอยู่", color = Color(0xFFFBBF24), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                            ) { Text("ปิด", fontSize = 11.sp) }
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(
                                onClick = { onAskUninstallSingle(app) },
                                enabled = !ui.svcBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text("ลบ", color = Color(0xFFFDA4AF), fontSize = 11.sp) }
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
