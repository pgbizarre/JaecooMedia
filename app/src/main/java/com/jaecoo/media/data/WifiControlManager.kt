package com.jaecoo.media.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.dhizuku.DhizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address

data class WifiScanNetwork(
    val ssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    val security: String,
    val isConnected: Boolean = false
)

data class SavedWifiNetwork(
    val networkId: String,
    val ssid: String,
    val security: String
)

data class WifiUiState(
    val isWifiEnabled: Boolean = false,
    val isConnected: Boolean = false,
    val connectedSsid: String? = null,
    val ipAddress: String? = null,
    val autoEnableWifiOnStart: Boolean = false,
    val autoPromptWifiIfStopped: Boolean = false,
    val preferredSsid: String = "",
    val preferredPassword: String = "",
    val preferredSecurity: String = "wpa2",
    val autoConnectPreferred: Boolean = false,
    val scanResults: List<WifiScanNetwork> = emptyList(),
    val savedNetworks: List<SavedWifiNetwork> = emptyList(),
    val isBusy: Boolean = false,
    val firmwareRejectedAutoEnable: Boolean = false,
    val shouldPromptSystemWifi: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class WifiControlManager(
    private val context: Context,
    private val dhizukuAppManager: DhizukuAppManager
) {
    private val prefs = context.getSharedPreferences("wifi_prefs", Context.MODE_PRIVATE)
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(
        WifiUiState(
            autoEnableWifiOnStart = prefs.getBoolean(KEY_AUTO_ENABLE_WIFI, false),
            autoPromptWifiIfStopped = prefs.getBoolean(KEY_AUTO_PROMPT_WIFI_IF_STOPPED, false),
            preferredSsid = prefs.getString(KEY_PREFERRED_SSID, "").orEmpty(),
            preferredPassword = prefs.getString(KEY_PREFERRED_PASS, "").orEmpty(),
            preferredSecurity = prefs.getString(KEY_PREFERRED_SEC, "wpa2") ?: "wpa2",
            autoConnectPreferred = prefs.getBoolean(KEY_AUTO_CONNECT_PREF, false)
        )
    )
    val uiState: StateFlow<WifiUiState> = _uiState.asStateFlow()

    @Volatile
    private var didAutoEnableAttempt = false

    init {
        scope.launch {
            dhizukuAppManager.status.collect { st ->
                if (st == DhizukuStatus.READY && !didAutoEnableAttempt && _uiState.value.autoEnableWifiOnStart) {
                    didAutoEnableAttempt = true
                    tryAutoEnableWifiOnStart()
                }
            }
        }
    }

    suspend fun refreshStatus() = withContext(Dispatchers.IO) {
        var enabled = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
        val hasWifiTransport = hasActiveWifiTransport()
        val ip = getWifiIpv4Address()

        var ssid: String? = null
        if (dhizukuAppManager.refreshStatus() == DhizukuStatus.READY) {
            dhizukuAppManager.getWifiStatusViaDhizuku().onSuccess { raw ->
                val parts = raw.split("|")
                if (parts.isNotEmpty()) {
                    enabled = parts[0].toBooleanStrictOrNull() ?: enabled
                }
                val parsedSsid = parts.getOrNull(1)?.trim()
                if (!parsedSsid.isNullOrBlank()) {
                    ssid = parsedSsid
                }
            }
        }

        if (ssid == null && hasWifiTransport) {
            @Suppress("DEPRECATION")
            val raw = runCatching { wifiManager.connectionInfo?.ssid }.getOrNull()
                ?.trim('"')
                ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            ssid = raw
        }

        _uiState.update {
            it.copy(
                isWifiEnabled = enabled,
                isConnected = hasWifiTransport || ip != null || ssid != null,
                connectedSsid = ssid,
                ipAddress = ip
            )
        }
    }

    suspend fun toggleWifi(enable: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                val ok = wifiManager.setWifiEnabled(enable)
                if (!ok) error("ไม่สามารถสลับสถานะ Wi-Fi ได้")
            } else {
                dhizukuAppManager.setWifiEnabled(enable).getOrThrow()
            }
            refreshStatus()
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = if (enable) "เปิด Wi-Fi ผ่าน Dhizuku แล้ว" else "ปิด Wi-Fi แล้ว"
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    errorMessage = err.message ?: "สั่งเปลี่ยนสถานะ Wi-Fi ไม่สำเร็จ"
                )
            }
        }
    }

    suspend fun scanNetworks(): Result<List<WifiScanNetwork>> = withContext(Dispatchers.IO) {
        runCatching {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val raw = dhizukuAppManager.getScanResultsViaDhizuku().getOrThrow()
            val connected = _uiState.value.connectedSsid
            val parsed = parseScanResults(raw, connected)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    scanResults = parsed,
                    statusMessage = if (parsed.isEmpty()) {
                        "ไม่พบผลสแกนจากระบบ (บางรุ่นต้องเปิด Location หรือกรอกชื่อ Hotspot เชื่อมต่อโดยตรงด้านบนแทนได้ครับ)"
                    } else {
                        "พบ ${parsed.size} เครือข่าย"
                    }
                )
            }
            parsed
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isBusy = false,
                    errorMessage = err.message ?: "สแกน Wi-Fi ไม่สำเร็จ"
                )
            }
        }
    }

    suspend fun connectToNetwork(ssid: String, security: String, password: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
                dhizukuAppManager.connectWifi(ssid.trim(), security, password).getOrThrow()
                prefs.edit()
                    .putString(KEY_PREFERRED_SSID, ssid.trim())
                    .putString(KEY_PREFERRED_PASS, password)
                    .putString(KEY_PREFERRED_SEC, security)
                    .apply()
                _uiState.update {
                    it.copy(
                        preferredSsid = ssid.trim(),
                        preferredPassword = password,
                        preferredSecurity = security
                    )
                }
                Thread.sleep(2000)
                refreshStatus()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "ส่งคำสั่งเชื่อมต่อ \"${ssid.trim()}\" ผ่าน Dhizuku แล้ว"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.message ?: "เชื่อมต่อ Wi-Fi ไม่สำเร็จ"
                    )
                }
            }
        }

    fun setAutoEnableWifiOnStart(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ENABLE_WIFI, enabled).apply()
        _uiState.update { it.copy(autoEnableWifiOnStart = enabled) }
        if (enabled) {
            scope.launch { tryAutoEnableWifiOnStart() }
        }
    }

    fun setAutoConnectPreferred(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CONNECT_PREF, enabled).apply()
        _uiState.update { it.copy(autoConnectPreferred = enabled) }
    }

    fun setAutoPromptWifiIfStopped(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PROMPT_WIFI_IF_STOPPED, enabled).apply()
        _uiState.update { it.copy(autoPromptWifiIfStopped = enabled) }
    }

    fun checkAndPromptWifiIfNeeded(): Boolean {
        val st = _uiState.value
        val enabledNow = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
        if (!st.autoEnableWifiOnStart || !st.autoPromptWifiIfStopped || enabledNow) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (st.firmwareRejectedAutoEnable || dhizukuAppManager.refreshStatus() != DhizukuStatus.READY)
        ) {
            openSystemWifiSettings()
            return true
        }
        return false
    }

    fun consumeWifiPromptFlag() {
        _uiState.update { it.copy(shouldPromptSystemWifi = false) }
    }

    fun savePreferredNetwork(ssid: String, security: String, password: String) {
        prefs.edit()
            .putString(KEY_PREFERRED_SSID, ssid.trim())
            .putString(KEY_PREFERRED_SEC, security)
            .putString(KEY_PREFERRED_PASS, password)
            .apply()
        _uiState.update {
            it.copy(
                preferredSsid = ssid.trim(),
                preferredSecurity = security,
                preferredPassword = password,
                statusMessage = "บันทึก Wi-Fi เป้าหมาย \"${ssid.trim()}\" แล้ว"
            )
        }
    }

    suspend fun tryAutoEnableWifiOnStart(fromBootReceiver: Boolean = false) = withContext(Dispatchers.IO) {
        val state = _uiState.value
        if (!state.autoEnableWifiOnStart) return@withContext

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            runCatching {
                if (!wifiManager.isWifiEnabled) wifiManager.setWifiEnabled(true)
            }
        } else if (dhizukuAppManager.refreshStatus() == DhizukuStatus.READY) {
            var enableRes = dhizukuAppManager.setWifiEnabled(true)
            if (enableRes.isFailure && !wifiManager.isWifiEnabled) {
                kotlinx.coroutines.delay(2_000L)
                enableRes = dhizukuAppManager.setWifiEnabled(true)
            }
            enableRes.onSuccess {
                _uiState.update { it.copy(firmwareRejectedAutoEnable = false, errorMessage = null) }
            }.onFailure { err ->
                val enabledNow = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
                val shouldPrompt = !fromBootReceiver && !enabledNow && _uiState.value.autoPromptWifiIfStopped
                _uiState.update {
                    it.copy(
                        firmwareRejectedAutoEnable = true,
                        shouldPromptSystemWifi = shouldPrompt,
                        errorMessage = err.message ?: "สั่งเปิด Wi-Fi อัตโนมัติไม่สำเร็จ"
                    )
                }
            }
            if (enableRes.isSuccess && state.autoConnectPreferred && state.preferredSsid.isNotBlank() && !hasActiveWifiTransport()) {
                kotlinx.coroutines.delay(1_500L)
                dhizukuAppManager.connectWifi(
                    state.preferredSsid,
                    state.preferredSecurity,
                    state.preferredPassword
                )
            }
        } else if (!fromBootReceiver && state.autoPromptWifiIfStopped && !runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)) {
            _uiState.update { it.copy(shouldPromptSystemWifi = true) }
        }
        refreshStatus()
    }

    fun openSystemWifiSettings() {
        val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun isWifiConnectedNow(): Boolean {
        return hasActiveWifiTransport() || getWifiIpv4Address() != null
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun parseScanResults(raw: String, connectedSsid: String?): List<WifiScanNetwork> {
        return raw.lines()
            .mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size < 4) return@mapNotNull null
                val ssid = parts[0].trim()
                val rssi = parts[1].trim().toIntOrNull() ?: -100
                val freq = parts[2].trim().toIntOrNull() ?: 0
                val sec = parts[3].trim()
                if (ssid.isBlank()) return@mapNotNull null
                WifiScanNetwork(
                    ssid = ssid,
                    rssi = rssi,
                    frequencyMhz = freq,
                    security = sec,
                    isConnected = ssid == connectedSsid
                )
            }
    }

    private fun hasActiveWifiTransport(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun getWifiIpv4Address(): String? {
        @Suppress("DEPRECATION")
        val networks = connectivityManager.allNetworks
        for (net in networks) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            val link = connectivityManager.getLinkProperties(net) ?: continue
            val ipv4 = link.linkAddresses.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
            if (!ipv4.isNullOrBlank()) return ipv4
        }
        return null
    }

    companion object {
        private const val KEY_AUTO_ENABLE_WIFI = "auto_enable_wifi_on_start"
        private const val KEY_AUTO_PROMPT_WIFI_IF_STOPPED = "auto_prompt_wifi_if_stopped"
        private const val KEY_AUTO_CONNECT_PREF = "auto_connect_preferred"
        private const val KEY_PREFERRED_SSID = "preferred_ssid"
        private const val KEY_PREFERRED_PASS = "preferred_pass"
        private const val KEY_PREFERRED_SEC = "preferred_sec"
    }
}
