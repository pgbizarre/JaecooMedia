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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InstallerUiState(
    val ipInput: String = "",
    val isScanning: Boolean = false,
    val isBusy: Boolean = false,
    val progressPct: Int? = null,
    val statusText: String = "พร้อมเชื่อมต่อจอรถผ่าน Hotspot / Wi-Fi",
    val discovered: List<DiscoveredCar> = emptyList(),
    val telemetry: CarTelemetry? = null,
    val logs: List<String> = listOf("[SYS] Jaecoo Studio Mobile v${BuildConfig.VERSION_NAME} ready.")
)

class InstallerViewModel(private val context: Context) : ViewModel() {
    private val prefs = context.getSharedPreferences("installer_prefs", Context.MODE_PRIVATE)
    private val client = CarProvisionClient(context.applicationContext)

    private val _ui = MutableStateFlow(
        InstallerUiState(ipInput = prefs.getString("last_ip", "").orEmpty())
    )
    val ui: StateFlow<InstallerUiState> = _ui.asStateFlow()

    fun updateIp(ip: String) {
        prefs.edit().putString("last_ip", ip.trim()).apply()
        _ui.update { it.copy(ipInput = ip) }
    }

    private fun log(tag: String, msg: String) {
        _ui.update { st ->
            st.copy(logs = (st.logs + "[$tag] $msg").takeLast(60))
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
            val tel = client.inspectCar(ip)
            _ui.update {
                it.copy(
                    isBusy = false,
                    telemetry = tel,
                    statusText = "ADB: ${if (tel.adbOpen) "เปิด" else "ปิด"} • HTTP: ${if (tel.httpOpen) "เปิด" else "ปิด"}"
                )
            }
            log("TEL", "IP=$ip Model=${tel.model.ifBlank { "-" }} Ver=${tel.jaecooVersion.ifBlank { "-" }} Owner=${tel.isDirectOwner}")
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

    fun uploadBackupZip(uri: Uri) {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, progressPct = 0, statusText = "กำลังอัปโหลดไฟล์สำรอง .zip...") }
            client.uploadBackupZipToCar(ip, uri) { pct ->
                _ui.update { it.copy(progressPct = pct, statusText = "กำลังอัปโหลด .zip • $pct%") }
            }.onSuccess { msg ->
                log("HTTP", msg)
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = msg) }
            }.onFailure { err ->
                log("ERR", err.message ?: "Upload failed")
                _ui.update { it.copy(isBusy = false, progressPct = null, statusText = "อัปโหลดไม่สำเร็จ: ${err.message}") }
            }
        }
    }

    fun downloadBackupToPhone() {
        val ip = _ui.value.ipInput.trim()
        if (ip.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, statusText = "กำลังดาวน์โหลด .zip ลงมือถือ...") }
            client.downloadLatestBackupToPhone(ip)
                .onSuccess { msg ->
                    log("HTTP", msg)
                    _ui.update { it.copy(isBusy = false, statusText = msg) }
                }
                .onFailure { err ->
                    log("ERR", err.message ?: "Download failed")
                    _ui.update { it.copy(isBusy = false, statusText = "ผิดพลาด: ${err.message}") }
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
                    "JAECOO STUDIO MOBILE",
                    color = Color(0xFF22D3EE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "ติดตั้งแอปและตั้งค่าจอรถจากมือถือ Android",
                    color = Color.White,
                    fontSize = 18.sp,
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        // Action Cards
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
