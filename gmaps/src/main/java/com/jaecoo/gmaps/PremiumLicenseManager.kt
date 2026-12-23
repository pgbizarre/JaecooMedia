package com.jaecoo.gmaps

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class LicenseUiState(
    val isUnlocked: Boolean = false,
    val isChecking: Boolean = false,
    val serverUrl: String = BuildConfig.PREMIUM_BASE_URL,
    val deviceId: String = "",
    val deviceLabel: String = "",
    val email: String = "",
    val displayName: String = "",
    val expiresAt: String? = null,
    val isOfflineGrace: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class PremiumLicenseManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _ui = MutableStateFlow(buildInitialState())
    val ui: StateFlow<LicenseUiState> = _ui.asStateFlow()

    private fun buildInitialState(): LicenseUiState {
        syncFromJaecooMediaBridge()

        val deviceId = resolveDeviceId()
        val deviceLabel = "${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})"
        val serverUrl = normalizeUrl(
            prefs.getString(KEY_SERVER_URL, BuildConfig.PREMIUM_BASE_URL).orEmpty()
        )
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        val displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty()
        val expiresAt = prefs.getString(KEY_EXPIRES_AT, null)
        val lastVerified = prefs.getLong(KEY_LAST_VERIFIED_MS, 0L)
        val graceValid = token.isNotBlank() &&
            email.isNotBlank() &&
            lastVerified > 0L &&
            (System.currentTimeMillis() - lastVerified) <= OFFLINE_GRACE_MS &&
            !isExpiredLocally(expiresAt)

        return LicenseUiState(
            isUnlocked = graceValid,
            serverUrl = serverUrl,
            deviceId = deviceId,
            deviceLabel = deviceLabel,
            email = email,
            displayName = displayName,
            expiresAt = expiresAt,
            isOfflineGrace = graceValid
        )
    }

    /**
     * Reads canonical car deviceId and active Premium session directly from JaecooMedia
     * only if JaecooMedia is signed by the exact same release certificate.
     */
    @Suppress("DEPRECATION")
    private fun syncFromJaecooMediaBridge() {
        runCatching {
            val pm = context.packageManager
            if (pm.checkSignatures(context.packageName, JAECOO_MEDIA_PACKAGE) != PackageManager.SIGNATURE_MATCH) {
                return
            }
            val bundle = context.contentResolver.call(
                Uri.parse(BRIDGE_URI),
                METHOD_GET_BRIDGE,
                null,
                null
            ) ?: return

            val bridgeDeviceId = bundle.getString("device_id").orEmpty()
            val bridgeServer = bundle.getString("server_url").orEmpty()
            val bridgeToken = bundle.getString("token").orEmpty()
            val bridgeEmail = bundle.getString("email").orEmpty()
            val bridgeName = bundle.getString("display_name").orEmpty()
            val bridgeExpires = bundle.getString("expires_at").orEmpty()

            val edit = prefs.edit()
            if (bridgeDeviceId.isNotBlank()) {
                edit.putString(KEY_DEVICE_ID, bridgeDeviceId)
            }
            if (bridgeServer.isNotBlank()) {
                edit.putString(KEY_SERVER_URL, normalizeUrl(bridgeServer))
            }
            // Only seed local token from JaecooMedia if local token is missing
            if (prefs.getString(KEY_TOKEN, "").isNullOrBlank() && bridgeToken.isNotBlank() && bridgeEmail.isNotBlank()) {
                edit.putString(KEY_TOKEN, bridgeToken)
                    .putString(KEY_EMAIL, bridgeEmail)
                    .putString(KEY_DISPLAY_NAME, bridgeName)
                    .putString(KEY_EXPIRES_AT, bridgeExpires.takeIf { it.isNotBlank() })
            }
            edit.apply()
        }
    }

    @SuppressLint("HardwareIds")
    private fun resolveDeviceId(): String {
        val saved = prefs.getString(KEY_DEVICE_ID, null)
        if (!saved.isNullOrBlank()) return saved

        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrDefault("")
        val raw = "$androidId|${Build.BOARD}|${Build.BRAND}|${Build.MODEL}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val id = "GM-" + digest.joinToString("") { "%02x".format(it) }.take(24)
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    fun updateServerUrl(newUrl: String) {
        val normalized = normalizeUrl(newUrl)
        prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
        _ui.update { it.copy(serverUrl = normalized, statusMessage = "บันทึก Server URL แล้ว", errorMessage = null) }
    }

    fun getAuthCredentials(): Triple<String, String, String> {
        val serverUrl = normalizeUrl(prefs.getString(KEY_SERVER_URL, BuildConfig.PREMIUM_BASE_URL).orEmpty())
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val deviceId = resolveDeviceId()
        return Triple(serverUrl, token, deviceId)
    }

    suspend fun verifyOnStartup(): Boolean = withContext(Dispatchers.IO) {
        syncFromJaecooMediaBridge()
        val deviceId = resolveDeviceId()
        val serverUrl = normalizeUrl(prefs.getString(KEY_SERVER_URL, BuildConfig.PREMIUM_BASE_URL).orEmpty())
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()

        if (token.isBlank()) {
            _ui.update { it.copy(isUnlocked = false, isChecking = false, deviceId = deviceId, serverUrl = serverUrl) }
            return@withContext false
        }

        _ui.update { it.copy(isChecking = true, deviceId = deviceId, serverUrl = serverUrl) }

        val result = runCatching {
            val req = Request.Builder()
                .url("$serverUrl/api/premium/verify")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .post("{}".toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                if (resp.code == 401 || resp.code == 403) {
                    clearSession()
                    val msg = json.optString("error").ifBlank { "สิทธิ์การใช้งานถูกยกเลิกหรือผูกกับเครื่องอื่นแล้ว" }
                    _ui.update {
                        it.copy(
                            isUnlocked = false,
                            isChecking = false,
                            isOfflineGrace = false,
                            email = "",
                            displayName = "",
                            expiresAt = null,
                            errorMessage = msg
                        )
                    }
                    return@withContext false
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error("HTTP ${resp.code}")
                }

                val userObj = json.optJSONObject("user") ?: JSONObject()
                val email = userObj.optString("email", prefs.getString(KEY_EMAIL, "").orEmpty())
                val displayName = userObj.optString("displayName").ifBlank { email }
                val expiresAt = userObj.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" }

                prefs.edit()
                    .putString(KEY_EMAIL, email)
                    .putString(KEY_DISPLAY_NAME, displayName)
                    .putString(KEY_EXPIRES_AT, expiresAt)
                    .putLong(KEY_LAST_VERIFIED_MS, System.currentTimeMillis())
                    .apply()

                _ui.update {
                    it.copy(
                        isUnlocked = true,
                        isChecking = false,
                        isOfflineGrace = false,
                        email = email,
                        displayName = displayName,
                        expiresAt = expiresAt,
                        errorMessage = null
                    )
                }
                true
            }
        }

        return@withContext result.getOrElse {
            // Network unreachable (e.g. inside parking garage): allow offline grace if previously verified recently
            val lastOk = prefs.getLong(KEY_LAST_VERIFIED_MS, 0L)
            val exp = prefs.getString(KEY_EXPIRES_AT, null)
            val graceOk = lastOk > 0L &&
                (System.currentTimeMillis() - lastOk) <= OFFLINE_GRACE_MS &&
                !isExpiredLocally(exp)
            _ui.update {
                it.copy(
                    isUnlocked = graceOk,
                    isChecking = false,
                    isOfflineGrace = graceOk,
                    errorMessage = if (graceOk) null else "กรุณาเชื่อมต่ออินเทอร์เน็ตเพื่อยืนยันสิทธิ์ Premium"
                )
            }
            graceOk
        }
    }

    suspend fun login(email: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        syncFromJaecooMediaBridge()
        val cleanEmail = email.trim().lowercase()
        val st = _ui.value
        val deviceId = resolveDeviceId()
        if (cleanEmail.isBlank() || password.isBlank()) {
            _ui.update { it.copy(errorMessage = "กรุณากรอกอีเมลและรหัสผ่าน") }
            return@withContext Result.failure(IllegalArgumentException("Missing credentials"))
        }

        _ui.update { it.copy(isChecking = true, errorMessage = null, statusMessage = null) }
        runCatching {
            val payload = JSONObject()
                .put("email", cleanEmail)
                .put("password", password)
                .put("deviceId", deviceId)
                .put("deviceLabel", st.deviceLabel)
            val req = Request.Builder()
                .url("${st.serverUrl}/api/premium/login")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "เข้าสู่ระบบไม่สำเร็จ (HTTP ${resp.code})" })
                }

                val token = json.getString("token")
                val userObj = json.optJSONObject("user") ?: JSONObject()
                val displayName = userObj.optString("displayName").ifBlank { cleanEmail }
                val expiresAt = userObj.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" }

                prefs.edit()
                    .putString(KEY_TOKEN, token)
                    .putString(KEY_EMAIL, cleanEmail)
                    .putString(KEY_DISPLAY_NAME, displayName)
                    .putString(KEY_EXPIRES_AT, expiresAt)
                    .putLong(KEY_LAST_VERIFIED_MS, System.currentTimeMillis())
                    .apply()

                _ui.update {
                    it.copy(
                        isUnlocked = true,
                        isChecking = false,
                        isOfflineGrace = false,
                        deviceId = deviceId,
                        email = cleanEmail,
                        displayName = displayName,
                        expiresAt = expiresAt,
                        statusMessage = "ปลดล็อกใช้งานสำเร็จ",
                        errorMessage = null
                    )
                }
            }
        }.onFailure { err ->
            _ui.update {
                it.copy(isChecking = false, errorMessage = err.message ?: "เข้าสู่ระบบไม่สำเร็จ")
            }
        }
    }

    suspend fun requestPasswordReset(email: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val st = _ui.value
        _ui.update { it.copy(isChecking = true, errorMessage = null, statusMessage = null) }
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
                val msg = json.optString("message").ifBlank { "สร้างรหัส OTP แล้ว" }
                _ui.update { it.copy(isChecking = false, statusMessage = msg) }
                msg
            }
        }.onFailure { err ->
            _ui.update { it.copy(isChecking = false, errorMessage = err.message) }
        }
    }

    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String): Result<String> =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim().lowercase()
            val st = _ui.value
            _ui.update { it.copy(isChecking = true, errorMessage = null, statusMessage = null) }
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
                    val msg = json.optString("message").ifBlank { "เปลี่ยนรหัสผ่านสำเร็จ" }
                    _ui.update { it.copy(isChecking = false, statusMessage = msg) }
                    msg
                }
            }.onFailure { err ->
                _ui.update { it.copy(isChecking = false, errorMessage = err.message) }
            }
        }

    fun signOut() {
        clearSession()
        _ui.update {
            it.copy(
                isUnlocked = false,
                isOfflineGrace = false,
                email = "",
                displayName = "",
                expiresAt = null,
                statusMessage = "ออกจากระบบแล้ว",
                errorMessage = null
            )
        }
    }

    private fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_LAST_VERIFIED_MS)
            .apply()
    }

    private fun isExpiredLocally(expiresAt: String?): Boolean {
        if (expiresAt.isNullOrBlank()) return false
        val millis = runCatching {
            if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(expiresAt.trim())) {
                java.time.LocalDate.parse(expiresAt.trim())
                    .plusDays(1)
                    .atStartOfDay(java.time.ZoneId.of("Asia/Bangkok"))
                    .toInstant()
                    .toEpochMilli()
            } else {
                java.time.Instant.parse(expiresAt.trim()).toEpochMilli()
            }
        }.getOrNull() ?: return false
        return System.currentTimeMillis() > millis
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return BuildConfig.PREMIUM_BASE_URL.trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }

    companion object {
        private const val JAECOO_MEDIA_PACKAGE = "com.jaecoo.media"
        private const val BRIDGE_URI = "content://com.jaecoo.media.premium.bridge"
        private const val METHOD_GET_BRIDGE = "get_license_bridge"

        private const val PREFS_NAME = "jaecoo_gmaps_license"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_EMAIL = "auth_email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_LAST_VERIFIED_MS = "last_verified_ms"
        private const val OFFLINE_GRACE_MS = 14L * 24L * 60L * 60L * 1000L
    }
}
