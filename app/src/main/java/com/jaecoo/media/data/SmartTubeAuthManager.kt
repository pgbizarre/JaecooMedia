package com.jaecoo.media.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import java.util.UUID
import java.util.concurrent.TimeUnit

data class TvAppSecrets(
    val clientId: String,
    val clientSecret: String,
    val visitorData: String?
)

class SmartTubeAuthManager(context: Context) {
    private val prefs = context.getSharedPreferences("smarttube_auth", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _accountState = MutableStateFlow(loadInitialAccountState())
    val accountState: StateFlow<GoogleAccountState> = _accountState.asStateFlow()

    @Volatile
    private var cachedSecrets: TvAppSecrets? = null

    private fun loadInitialAccountState(): GoogleAccountState {
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null)
        return GoogleAccountState(
            isLoggedIn = !refreshToken.isNullOrBlank(),
            accountName = prefs.getString(KEY_ACCOUNT_NAME, null),
            accountEmail = prefs.getString(KEY_ACCOUNT_EMAIL, null)
        )
    }

    private fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun getCachedVisitorDataOnly(): String? {
        return cachedSecrets?.visitorData ?: prefs.getString(KEY_VISITOR_DATA, null)
    }

    suspend fun getVisitorData(): String? = withContext(Dispatchers.IO) {
        cachedSecrets?.visitorData ?: prefs.getString(KEY_VISITOR_DATA, null)
            ?: runCatching { fetchTvSecrets().visitorData }.getOrNull()
    }

    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return@withContext null
        val accessToken = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)

        if (!accessToken.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return@withContext accessToken
        }

        runCatching {
            val secrets = fetchTvSecrets()
            val payload = JSONObject().apply {
                put("refresh_token", refreshToken)
                put("client_id", secrets.clientId)
                put("client_secret", secrets.clientSecret)
                put("grant_type", "refresh_token")
            }
            val respJson = postJson("https://www.youtube.com/o/oauth2/token", payload.toString())
            val newToken = respJson.optString("access_token")
            val expiresIn = respJson.optLong("expires_in", 3600L)
            if (newToken.isBlank()) error("ไม่สามารถต่ออายุ Token ได้")

            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, newToken)
                .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
                .apply()
            newToken
        }.getOrNull()
    }

    suspend fun startAndPollDeviceLogin(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            _accountState.update {
                it.copy(
                    isStartingLogin = true,
                    isPollingLogin = false,
                    userCode = null,
                    verificationUrl = null,
                    authError = null
                )
            }

            val secrets = fetchTvSecrets()
            val devicePayload = JSONObject().apply {
                put("client_id", secrets.clientId)
                put("device_id", getOrCreateDeviceId())
                put("model_name", "ytlr::")
                put("scope", "http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content")
            }
            val codeJson = postJson("https://www.youtube.com/o/oauth2/device/code", devicePayload.toString())
            val userCode = codeJson.optString("user_code")
            val deviceCode = codeJson.optString("device_code")
            val verificationUrl = codeJson.optString("verification_url", "https://www.google.com/device")
            val verificationUrlComplete = codeJson.optString("verification_url_complete")
                .takeIf { it.isNotBlank() }
                ?: Uri.parse(verificationUrl)
                    .buildUpon()
                    .appendQueryParameter("user_code", userCode)
                    .build()
                    .toString()
            val intervalSec = codeJson.optLong("interval", 4L).coerceAtLeast(3L)

            if (userCode.isBlank() || deviceCode.isBlank()) {
                error("ไม่สามารถขอรหัสยืนยันจาก Google ได้")
            }

            _accountState.update {
                it.copy(
                    isStartingLogin = false,
                    isPollingLogin = true,
                    userCode = userCode,
                    verificationUrl = verificationUrlComplete,
                    authError = null
                )
            }

            // Poll up to ~5 minutes while user confirms on phone
            val maxAttempts = 80
            var grantedAccessToken: String? = null
            var grantedRefreshToken: String? = null
            var grantedExpiresIn = 3600L

            for (i in 0 until maxAttempts) {
                if (!_accountState.value.isPollingLogin) {
                    error("ยกเลิกการเข้าสู่ระบบ")
                }
                delay(intervalSec * 1000L)

                val tokenPayload = JSONObject().apply {
                    put("code", deviceCode)
                    put("client_id", secrets.clientId)
                    put("client_secret", secrets.clientSecret)
                    put("grant_type", "http://oauth.net/grant_type/device/1.0")
                }

                val resp = postJsonAllowHttpError("https://www.youtube.com/o/oauth2/token", tokenPayload.toString())
                val access = resp.optString("access_token")
                val refresh = resp.optString("refresh_token")
                if (access.isNotBlank() && refresh.isNotBlank()) {
                    grantedAccessToken = access
                    grantedRefreshToken = refresh
                    grantedExpiresIn = resp.optLong("expires_in", 3600L)
                    break
                }
                val err = resp.optString("error")
                if (err.isNotBlank() && err != "authorization_pending" && err != "slow_down") {
                    error("เข้าสู่ระบบไม่สำเร็จ: $err")
                }
            }

            val finalAccess = grantedAccessToken ?: error("หมดเวลายืนยันรหัส กรุณาลองใหม่อีกครั้ง")
            val finalRefresh = grantedRefreshToken ?: error("ไม่ได้รับ Refresh Token")

            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, finalAccess)
                .putString(KEY_REFRESH_TOKEN, finalRefresh)
                .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + grantedExpiresIn * 1000L)
                .apply()

            val (accName, accEmail) = fetchAccountInfo(finalAccess)
            prefs.edit()
                .putString(KEY_ACCOUNT_NAME, accName)
                .putString(KEY_ACCOUNT_EMAIL, accEmail)
                .apply()

            _accountState.update {
                GoogleAccountState(
                    isLoggedIn = true,
                    accountName = accName,
                    accountEmail = accEmail
                )
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) {
                cancelLogin()
                throw err
            }
            val msg = when (err) {
                is java.net.UnknownHostException -> "ไม่มีอินเทอร์เน็ต กรุณาต่อ Wi-Fi / Hotspot บนรถก่อน"
                else -> err.message ?: "เข้าสู่ระบบ Google ไม่สำเร็จ"
            }
            _accountState.update {
                it.copy(
                    isStartingLogin = false,
                    isPollingLogin = false,
                    authError = msg
                )
            }
        }
    }

    fun cancelLogin() {
        _accountState.update {
            it.copy(
                isStartingLogin = false,
                isPollingLogin = false,
                userCode = null,
                verificationUrl = null,
                authError = null
            )
        }
    }

    fun signOut() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_ACCOUNT_EMAIL)
            .apply()
        _accountState.value = GoogleAccountState(isLoggedIn = false)
    }

    private fun fetchAccountInfo(accessToken: String): Pair<String, String?> {
        return runCatching {
            val bodyJson = JSONObject().apply {
                put(
                    "context",
                    JSONObject().apply {
                        put(
                            "client",
                            JSONObject().apply {
                                put("clientName", TV_CLIENT_NAME)
                                put("clientVersion", TV_CLIENT_VERSION)
                                put("hl", "th")
                                put("gl", "TH")
                            }
                        )
                    }
                )
                put(
                    "accountReadMask",
                    JSONObject().apply {
                        put("returnOwner", true)
                        put("returnBrandAccounts", true)
                        put("returnPersonaAccounts", false)
                    }
                )
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/account/accounts_list?key=$API_KEY")
                .header("User-Agent", TV_USER_AGENT)
                .header("Authorization", "Bearer $accessToken")
                .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val respText = client.newCall(req).execute().use { it.body?.string().orEmpty() }
            val json = JSONObject(respText)
            val name = findFirstAccountName(json) ?: "บัญชี Google"
            val email = findFirstAccountEmail(json)
            name to email
        }.getOrDefault("บัญชี Google" to null)
    }

    private fun findFirstAccountName(obj: JSONObject): String? {
        if (obj.has("accountName")) {
            val acc = obj.optJSONObject("accountName")
            val text = acc?.optString("simpleText")?.takeIf { it.isNotBlank() }
                ?: acc?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            if (!text.isNullOrBlank()) return text
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = obj.opt(k)) {
                is JSONObject -> findFirstAccountName(v)?.let { return it }
                is org.json.JSONArray -> {
                    for (i in 0 until v.length()) {
                        (v.opt(i) as? JSONObject)?.let { item ->
                            findFirstAccountName(item)?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun findFirstAccountEmail(obj: JSONObject): String? {
        if (obj.has("accountByline")) {
            val byline = obj.optJSONObject("accountByline")
            val text = byline?.optString("simpleText")?.takeIf { it.contains("@") }
                ?: byline?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")?.takeIf { it.contains("@") }
            if (!text.isNullOrBlank()) return text
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = obj.opt(k)) {
                is JSONObject -> findFirstAccountEmail(v)?.let { return it }
                is org.json.JSONArray -> {
                    for (i in 0 until v.length()) {
                        (v.opt(i) as? JSONObject)?.let { item ->
                            findFirstAccountEmail(item)?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun fetchTvSecrets(): TvAppSecrets {
        cachedSecrets?.let { return it }

        val tvReq = Request.Builder()
            .url("https://www.youtube.com/tv")
            .header("User-Agent", TV_USER_AGENT)
            .build()

        val tvHtml = client.newCall(tvReq).execute().use { resp ->
            if (!resp.isSuccessful) error("โหลดหน้า YouTube TV ไม่สำเร็จ (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }

        val visitorData = Regex(""""visitorData":"(.*?)"""").find(tvHtml)?.groupValues?.getOrNull(1)
        if (!visitorData.isNullOrBlank()) {
            prefs.edit().putString(KEY_VISITOR_DATA, visitorData).apply()
        }

        val rawClientPath = Regex("""id="base-js"\s+src="(.*?)"""").find(tvHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""\.src\s*=\s*'(.*?m=base)'""").find(tvHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""\.src\s*=\s*'(.*?)';\s*.\.id\s*=\s*'base-js'""").find(tvHtml)?.groupValues?.getOrNull(1)
            ?: error("ไม่พบสคริปต์ยืนยันตัวตน YouTube TV")

        val cleanPath = rawClientPath.replace("\\/", "/")
        val clientUrl = if (cleanPath.startsWith("http")) cleanPath else "https://www.youtube.com$cleanPath"

        val jsText = fetchJsText(clientUrl)
            ?: fetchJsText(
                clientUrl.replace("/dg=0/", "/exm=base/ed=1/").replace("/m=base", "/m=main")
            )
            ?: error("โหลดสคริปต์ OAuth ของ YouTube TV ไม่สำเร็จ")

        val match = Regex("""clientId:"([-\w]+\.apps\.googleusercontent\.com)",\n?[$\w]+:"(\w+)"""")
            .find(jsText)
            ?: Regex("""var [$\w]+="([-\w]+\.apps\.googleusercontent\.com)",\n?[$\w]+="(\w+)"""")
                .find(jsText)
            ?: error("ไม่พบ Client ID ของ YouTube TV")

        val secrets = TvAppSecrets(
            clientId = match.groupValues[1],
            clientSecret = match.groupValues[2],
            visitorData = visitorData
        )
        cachedSecrets = secrets
        return secrets
    }

    private fun fetchJsText(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", TV_USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun postJson(url: String, jsonBody: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", TV_USER_AGENT)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}: $body")
            }
            return JSONObject(body)
        }
    }

    private fun postJsonAllowHttpError(url: String, jsonBody: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", TV_USER_AGENT)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            return runCatching { JSONObject(body) }.getOrDefault(JSONObject())
        }
    }

    companion object {
        const val API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        const val TV_CLIENT_NAME = "TVHTML5"
        const val TV_CLIENT_VERSION = "7.20261202.16.00"
        const val TV_USER_AGENT =
            "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_ACCOUNT_NAME = "account_name"
        private const val KEY_ACCOUNT_EMAIL = "account_email"
        private const val KEY_VISITOR_DATA = "visitor_data"
    }
}
