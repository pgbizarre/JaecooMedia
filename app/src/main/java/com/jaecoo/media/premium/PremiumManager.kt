package com.jaecoo.media.premium

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.jaecoo.media.BuildConfig
import com.jaecoo.media.data.AppUpdater
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.dhizuku.DhizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class PremiumUiState(
    val serverUrl: String = BuildConfig.PREMIUM_BASE_URL,
    val deviceId: String = "",
    val deviceLabel: String = "",
    val isLoggedIn: Boolean = false,
    val email: String = "",
    val displayName: String = "",
    val expiresAt: String? = null,
    val gmapsAvailable: Boolean = false,
    val gmapsVersionName: String = "",
    val gmapsVersionCode: Int = 0,
    val gmapsSizeBytes: Long = 0L,
    val isGmapsInstalled: Boolean = false,
    val installedGmapsVersion: String? = null,
    val isLoading: Boolean = false,
    val resetRequested: Boolean = false,
    val isDownloadingGmaps: Boolean = false,
    val downloadProgress: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class PremiumManager(
    private val context: Context,
    private val appUpdater: AppUpdater,
    private val dhizukuAppManager: DhizukuAppManager
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<PremiumUiState> = _uiState.asStateFlow()

    private fun loadInitialState(): PremiumUiState {
        val deviceId = getOrCreateDeviceId()
        val deviceLabel = "${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})"
        val serverUrl = normalizeBaseUrl(
            prefs.getString(KEY_SERVER_URL, BuildConfig.PREMIUM_BASE_URL).orEmpty()
        )
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        val displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty()
        val expiresAt = prefs.getString(KEY_EXPIRES_AT, null)
        val gmapsVer = prefs.getString(KEY_GMAPS_VER, "").orEmpty()
        val gmapsCode = prefs.getInt(KEY_GMAPS_CODE, 0)
        val gmapsSize = prefs.getLong(KEY_GMAPS_SIZE, 0L)
        val gmapsAvail = prefs.getBoolean(KEY_GMAPS_AVAIL, false)
        val (installed, installedVer) = inspectInstalledGmaps()

        return PremiumUiState(
            serverUrl = serverUrl,
            deviceId = deviceId,
            deviceLabel = deviceLabel,
            isLoggedIn = token.isNotBlank() && email.isNotBlank(),
            email = email,
            displayName = displayName,
            expiresAt = expiresAt,
            gmapsAvailable = gmapsAvail,
            gmapsVersionName = gmapsVer,
            gmapsVersionCode = gmapsCode,
            gmapsSizeBytes = gmapsSize,
            isGmapsInstalled = installed,
            installedGmapsVersion = installedVer
        )
    }

    @SuppressLint("HardwareIds", "MissingPermission")
    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing

        val serial = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Build.getSerial() else ""
        }.getOrDefault("").takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }

        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrDefault("")

        val raw = "${serial ?: androidId}|${Build.BOARD}|${Build.BRAND}|${Build.MODEL}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        val id = "J5-$hex"
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    fun getBridgeData(): Map<String, String> {
        val st = _uiState.value
        return mapOf(
            "device_id" to st.deviceId,
            "device_label" to st.deviceLabel,
            "server_url" to st.serverUrl,
            "token" to prefs.getString(KEY_TOKEN, "").orEmpty(),
            "email" to st.email,
            "display_name" to st.displayName,
            "expires_at" to (st.expiresAt ?: "")
        )
    }

    fun refreshInstalledStatus() {
        val (installed, installedVer) = inspectInstalledGmaps()
        _uiState.update {
            it.copy(isGmapsInstalled = installed, installedGmapsVersion = installedVer)
        }
    }

    private fun inspectInstalledGmaps(): Pair<Boolean, String?> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    GMAPS_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(GMAPS_PACKAGE, 0)
            }
            true to info.versionName
        }.getOrElse { false to null }
    }

    fun updateServerUrl(newUrl: String) {
        val normalized = normalizeBaseUrl(newUrl)
        prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
        _uiState.update {
            it.copy(serverUrl = normalized, statusMessage = "บันทึก Server URL: $normalized", errorMessage = null)
        }
    }

    suspend fun login(email: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val st = _uiState.value
        if (cleanEmail.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "กรุณากรอกอีเมลและรหัสผ่าน") }
            return@withContext Result.failure(IllegalArgumentException("กรุณากรอกอีเมลและรหัสผ่าน"))
        }

        _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
        runCatching {
            val payload = JSONObject()
                .put("email", cleanEmail)
                .put("password", password)
                .put("deviceId", st.deviceId)
                .put("deviceLabel", st.deviceLabel)
            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/login")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "เข้าสู่ระบบไม่สำเร็จ (HTTP ${resp.code})" })
                }

                val token = json.getString("token")
                val userObj = json.optJSONObject("user") ?: JSONObject()
                val gmapsObj = json.optJSONObject("gmaps") ?: JSONObject()
                val displayName = userObj.optString("displayName").ifBlank { cleanEmail }
                val expiresAt = userObj.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" }
                val gAvail = gmapsObj.optBoolean("available", false)
                val gVer = gmapsObj.optString("versionName", "")
                val gCode = gmapsObj.optInt("versionCode", 0)
                val gSize = gmapsObj.optLong("sizeBytes", 0L)

                prefs.edit()
                    .putString(KEY_TOKEN, token)
                    .putString(KEY_EMAIL, cleanEmail)
                    .putString(KEY_DISPLAY_NAME, displayName)
                    .putString(KEY_EXPIRES_AT, expiresAt)
                    .putBoolean(KEY_GMAPS_AVAIL, gAvail)
                    .putString(KEY_GMAPS_VER, gVer)
                    .putInt(KEY_GMAPS_CODE, gCode)
                    .putLong(KEY_GMAPS_SIZE, gSize)
                    .apply()

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoggedIn = true,
                        email = cleanEmail,
                        displayName = displayName,
                        expiresAt = expiresAt,
                        gmapsAvailable = gAvail,
                        gmapsVersionName = gVer,
                        gmapsVersionCode = gCode,
                        gmapsSizeBytes = gSize,
                        statusMessage = "เข้าสู่ระบบสำเร็จ! ผูกบัญชีกับเครื่องนี้แล้ว",
                        errorMessage = null
                    )
                }
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(isLoading = false, errorMessage = err.message ?: "เชื่อมต่อเซิร์ฟเวอร์ไม่สำเร็จ")
            }
        }
    }

    suspend fun verifySession(): Result<Unit> = withContext(Dispatchers.IO) {
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val st = _uiState.value
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("ยังไม่ได้เข้าสู่ระบบ"))
        }

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        runCatching {
            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/verify")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", st.deviceId)
                .post("{}".toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    if (resp.code == 401 || resp.code == 403) {
                        clearAuthLocal()
                    }
                    error(json.optString("error").ifBlank { "ตรวจสอบสิทธิ์ไม่สำเร็จ (HTTP ${resp.code})" })
                }

                val userObj = json.optJSONObject("user") ?: JSONObject()
                val gmapsObj = json.optJSONObject("gmaps") ?: JSONObject()
                val email = userObj.optString("email", st.email)
                val displayName = userObj.optString("displayName").ifBlank { email }
                val expiresAt = userObj.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" }
                val gAvail = gmapsObj.optBoolean("available", false)
                val gVer = gmapsObj.optString("versionName", "")
                val gCode = gmapsObj.optInt("versionCode", 0)
                val gSize = gmapsObj.optLong("sizeBytes", 0L)

                prefs.edit()
                    .putString(KEY_EMAIL, email)
                    .putString(KEY_DISPLAY_NAME, displayName)
                    .putString(KEY_EXPIRES_AT, expiresAt)
                    .putBoolean(KEY_GMAPS_AVAIL, gAvail)
                    .putString(KEY_GMAPS_VER, gVer)
                    .putInt(KEY_GMAPS_CODE, gCode)
                    .putLong(KEY_GMAPS_SIZE, gSize)
                    .apply()

                refreshInstalledStatus()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoggedIn = true,
                        email = email,
                        displayName = displayName,
                        expiresAt = expiresAt,
                        gmapsAvailable = gAvail,
                        gmapsVersionName = gVer,
                        gmapsVersionCode = gCode,
                        gmapsSizeBytes = gSize,
                        statusMessage = "สิทธิ์ Premium พร้อมใช้งาน",
                        errorMessage = null
                    )
                }
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(isLoading = false, errorMessage = err.message ?: "ตรวจสอบสิทธิ์ไม่สำเร็จ")
            }
        }
    }

    suspend fun requestPasswordReset(email: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val st = _uiState.value
        if (cleanEmail.isBlank()) {
            _uiState.update { it.copy(errorMessage = "กรุณากรอกอีเมลที่ใช้สมัคร") }
            return@withContext Result.failure(IllegalArgumentException("กรุณากรอกอีเมล"))
        }

        _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
        runCatching {
            val payload = JSONObject().put("email", cleanEmail)
            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/reset-request")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "ขอรหัส OTP ไม่สำเร็จ" })
                }
                val msg = json.optString("message").ifBlank { "ส่งคำขอรีเซ็ตรหัสผ่านแล้ว" }
                _uiState.update {
                    it.copy(isLoading = false, resetRequested = true, statusMessage = msg, errorMessage = null)
                }
                msg
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
        }
    }

    suspend fun confirmPasswordReset(
        email: String,
        code: String,
        newPassword: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val st = _uiState.value
        _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
        runCatching {
            val payload = JSONObject()
                .put("email", cleanEmail)
                .put("code", code.trim())
                .put("newPassword", newPassword)
            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/reset-confirm")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "เปลี่ยนรหัสผ่านไม่สำเร็จ" })
                }
                val msg = json.optString("message").ifBlank { "เปลี่ยนรหัสผ่านสำเร็จ!" }
                _uiState.update {
                    it.copy(isLoading = false, resetRequested = false, statusMessage = msg, errorMessage = null)
                }
                msg
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
        }
    }

    suspend fun downloadAndInstallGmaps(): Result<String> = withContext(Dispatchers.IO) {
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val st = _uiState.value
        if (token.isBlank()) {
            _uiState.update { it.copy(errorMessage = "กรุณาเข้าสู่ระบบ Premium ก่อนดาวน์โหลด") }
            return@withContext Result.failure(IllegalStateException("Not logged in"))
        }

        _uiState.update {
            it.copy(
                isDownloadingGmaps = true,
                downloadProgress = 0,
                statusMessage = "กำลังดาวน์โหลด JaecooGMaps จาก Private R2...",
                errorMessage = null
            )
        }

        val downloadResult = runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val destFile = File(updatesDir, "JaecooGMaps-premium.apk")
            if (destFile.exists()) destFile.delete()

            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/download-gmaps")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", st.deviceId)
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    val msg = runCatching { JSONObject(errText).optString("error") }.getOrNull()
                    error(msg?.takeIf { it.isNotBlank() } ?: "ดาวน์โหลดไม่สำเร็จ (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("ไม่พบข้อมูลไฟล์ APK")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var readTotal = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            if (total > 0) {
                                val pct = ((readTotal * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _uiState.update { it.copy(downloadProgress = pct) }
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (destFile.length() < 1_000_000L) {
                destFile.delete()
                error("ไฟล์ APK ที่ดาวน์โหลดไม่สมบูรณ์")
            }
            val header = destFile.inputStream().use { ins ->
                ByteArray(2).also { ins.read(it) }
            }
            if (header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()) {
                destFile.delete()
                error("ข้อมูลที่ได้รับไม่ใช่ไฟล์ APK")
            }
            destFile
        }

        val apkFile = downloadResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    isDownloadingGmaps = false,
                    errorMessage = err.message ?: "ดาวน์โหลดไม่สำเร็จ",
                    statusMessage = null
                )
            }
            return@withContext Result.failure(err)
        }

        _uiState.update {
            it.copy(
                isDownloadingGmaps = false,
                downloadProgress = 100,
                statusMessage = "ดาวน์โหลดสำเร็จ! กำลังติดตั้ง JaecooGMaps..."
            )
        }

        // Silent install via Direct Device Owner / Dhizuku, fallback to Android Installer UI
        if (dhizukuAppManager.refreshStatus() == DhizukuStatus.READY) {
            val installRes = dhizukuAppManager.installApk(
                apkFile = apkFile,
                refreshLauncherAfterUpdate = false
            )
            if (installRes.isSuccess) {
                refreshInstalledStatus()
                _uiState.update {
                    it.copy(
                        statusMessage = "ส่งคำสั่งติดตั้ง JaecooGMaps เรียบร้อยแล้ว รอสักครู่ระบบจะเปิดใช้งานได้ทันที",
                        errorMessage = null
                    )
                }
                return@withContext Result.success("ติดตั้งเรียบร้อยแล้ว")
            }
        }

        val fallback = appUpdater.launchInstaller(apkFile, markSelfOta = false)
        fallback.onSuccess { msg ->
            _uiState.update { it.copy(statusMessage = msg, errorMessage = null) }
        }.onFailure { err ->
            _uiState.update { it.copy(errorMessage = "เปิดตัวติดตั้งไม่สำเร็จ: ${err.message}") }
        }
        return@withContext fallback
    }

    fun openInstalledGmaps(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(GMAPS_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun logout() {
        clearAuthLocal()
        _uiState.update {
            it.copy(
                statusMessage = "ออกจากระบบแล้ว",
                errorMessage = null
            )
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun clearAuthLocal() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_EXPIRES_AT)
            .apply()
        _uiState.update {
            it.copy(
                isLoggedIn = false,
                email = "",
                displayName = "",
                expiresAt = null
            )
        }
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return BuildConfig.PREMIUM_BASE_URL.trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    companion object {
        const val GMAPS_PACKAGE = "com.jaecoo.gmaps"
        private const val PREFS_NAME = "jaecoo_premium"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_EMAIL = "auth_email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_GMAPS_AVAIL = "gmaps_avail"
        private const val KEY_GMAPS_VER = "gmaps_ver"
        private const val KEY_GMAPS_CODE = "gmaps_code"
        private const val KEY_GMAPS_SIZE = "gmaps_size"
    }
}
