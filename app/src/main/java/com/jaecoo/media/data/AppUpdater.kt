package com.jaecoo.media.data

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.jaecoo.media.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val versionName: String,
    val versionCode: Int?,
    val apkUrl: String,
    val changelog: String,
    val isNewer: Boolean,
    val isDirectApk: Boolean = false
)

class AppUpdater(private val context: Context) {

    private val prefs = context.getSharedPreferences("jaecoo_updater", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getSavedUpdateUrl(): String {
        val saved = prefs.getString(KEY_UPDATE_URL, null)
        return if (saved.isNullOrBlank()) DEFAULT_UPDATE_URL else saved
    }

    fun saveUpdateUrl(url: String) {
        prefs.edit().putString(KEY_UPDATE_URL, url.trim()).apply()
    }

    suspend fun checkForUpdate(rawUrl: String): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) error("กรุณาใส่ลิงก์อัปเดตก่อนครับ")
            saveUpdateUrl(trimmed)

            val cleanPath = trimmed.substringBefore('?').lowercase()
            if (cleanPath.endsWith(".apk")) {
                return@runCatching UpdateInfo(
                    versionName = "ไฟล์ APK ล่าสุด",
                    versionCode = null,
                    apkUrl = trimmed,
                    changelog = "ดาวน์โหลดและติดตั้งไฟล์ APK จากลิงก์โดยตรง",
                    isNewer = true,
                    isDirectApk = true
                )
            }

            val targetUrl = normalizeGitHubUrl(trimmed)
            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "JaecooMedia/${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/json")
                .build()

            val jsonText = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("ตรวจสอบอัปเดตไม่สำเร็จ (HTTP ${resp.code})")
                resp.body?.string() ?: error("ไม่ได้รับข้อมูลอัปเดต")
            }

            val json = JSONObject(jsonText)

            // 1. GitHub Releases API format
            if (json.has("tag_name") && json.has("assets")) {
                val tag = json.optString("tag_name").removePrefix("v").trim()
                val body = json.optString("body", "").trim()
                val assets = json.getJSONArray("assets")

                data class ApkCandidate(val name: String, val url: String, val version: String)
                val mediaCandidates = mutableListOf<ApkCandidate>()
                val fallbackCandidates = mutableListOf<ApkCandidate>()

                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val assetName = asset.optString("name", "")
                    val dlUrl = asset.optString("browser_download_url", "").trim()
                    if (!assetName.endsWith(".apk", ignoreCase = true) || dlUrl.isBlank()) continue
                    if (assetName.contains("JaecooInstaller", ignoreCase = true)) continue

                    val parsedVer = extractVersionFromFileName(assetName)
                    val item = ApkCandidate(assetName, dlUrl, parsedVer)
                    if (assetName.startsWith("JaecooMedia", ignoreCase = true)) {
                        mediaCandidates.add(item)
                    } else {
                        fallbackCandidates.add(item)
                    }
                }

                val pool = mediaCandidates.ifEmpty { fallbackCandidates }
                val best = pool.maxWithOrNull { a, b -> compareSemVer(a.version, b.version) }
                    ?: error("ไม่พบไฟล์ JaecooMedia .apk ใน Release ล่าสุด ($tag)")

                val resolvedVersion = best.version.ifBlank { tag }.ifBlank { "Latest" }
                val isNewer = isRemoteVersionNewer(resolvedVersion, BuildConfig.VERSION_NAME)
                return@runCatching UpdateInfo(
                    versionName = resolvedVersion,
                    versionCode = null,
                    apkUrl = best.url,
                    changelog = body.ifBlank { "เวอร์ชันใหม่จาก GitHub Release (${best.name})" },
                    isNewer = isNewer
                )
            }

            // 2. Custom version.json format
            val versionCode = json.optInt("versionCode", -1).takeIf { it > 0 }
            val versionName = json.optString("versionName", "ใหม่")
            val apkUrl = json.optString("apkUrl", "").trim()
            val changelog = json.optString("changelog", "").trim()
            if (apkUrl.isBlank()) {
                error("ไม่พบค่า apkUrl ในไฟล์ JSON")
            }
            val isNewer = when {
                versionCode != null -> versionCode > BuildConfig.VERSION_CODE
                else -> versionName != BuildConfig.VERSION_NAME
            }

            UpdateInfo(
                versionName = versionName,
                versionCode = versionCode,
                apkUrl = apkUrl,
                changelog = changelog.ifBlank { "มีอัปเดตเวอร์ชันใหม่พร้อมติดตั้ง" },
                isNewer = isNewer
            )
        }
    }

    suspend fun downloadApk(
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val destFile = File(updatesDir, "JaecooMedia-update.apk")
            if (destFile.exists()) destFile.delete()

            val request = Request.Builder()
                .url(apkUrl)
                .header("User-Agent", "JaecooMedia/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("ดาวน์โหลด APK ไม่สำเร็จ (HTTP ${resp.code})")
                val body = resp.body ?: error("ไฟล์ APK ว่างเปล่า")
                val totalBytes = body.contentLength()

                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastPct = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (destFile.length() < 100_000L) {
                destFile.delete()
                error("ไฟล์ที่โหลดไม่ใช่ APK ที่สมบูรณ์ (ขนาดเล็กเกินไป)")
            }
            val header = destFile.inputStream().use { ins ->
                val b = ByteArray(2)
                ins.read(b)
                b
            }
            if (header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()) {
                destFile.delete()
                error("ลิงก์ไม่ได้ส่งกลับมาเป็นไฟล์ .apk (อาจเป็นหน้าเว็บ)")
            }

            onProgress(100)
            destFile
        }
    }

    fun launchInstaller(apkFile: File, markSelfOta: Boolean = true): Result<String> = runCatching {
        if (markSelfOta) {
            OtaPostUpdateHelper.markPendingOta(context, refreshLauncher = true)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (viewIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(viewIntent)
            return@runCatching "เปิดตัวติดตั้งแล้ว"
        }

        @Suppress("DEPRECATION")
        val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = uri
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (installIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(installIntent)
            return@runCatching "เปิดตัวติดตั้งแล้ว"
        }

        // Fallback for car head units that strip ACTION_VIEW / ACTION_INSTALL_PACKAGE
        installViaSession(apkFile)
        "ส่งคำขอติดตั้งไปยังระบบ Android แล้ว"
    }

    private fun installViaSession(apkFile: File) {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = packageInstaller.createSession(params)
        packageInstaller.openSession(sessionId).use { session ->
            apkFile.inputStream().use { input ->
                session.openWrite("jaecoo_update", 0, apkFile.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                action = "com.jaecoo.media.INSTALL_COMMIT"
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                flags
            )
            session.commit(pendingIntent.intentSender)
        }
    }

    suspend fun saveToDownloads(apkFile: File, fileName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = if (fileName.endsWith(".apk", true)) fileName else "$fileName.apk"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("ไม่สามารถสร้างไฟล์ใน Download ได้")
                resolver.openOutputStream(destUri)?.use { out ->
                    apkFile.inputStream().use { it.copyTo(out) }
                } ?: error("ไม่สามารถเขียนไฟล์ลง Download ได้")
                "บันทึกไฟล์ไปที่ Download/$safeName แล้ว (เปิดติดตั้งผ่าน File Manager ได้เลย)"
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val dest = File(dir, safeName)
                apkFile.copyTo(dest, overwrite = true)
                "บันทึกไฟล์ไปที่ ${dest.absolutePath} แล้ว"
            }
        }
    }

    private fun extractVersionFromFileName(name: String): String {
        val m = Regex("""-v?(\d+(?:\.\d+)+)(?:-[A-Za-z0-9]+)?\.apk$""", RegexOption.IGNORE_CASE)
            .find(name.trim())
        return m?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun parseSemVerParts(ver: String): List<Int> {
        val clean = ver.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val parts = clean.split(".").mapNotNull { it.toIntOrNull() }
        return parts.ifEmpty { listOf(0) }
    }

    private fun compareSemVer(a: String, b: String): Int {
        val va = parseSemVerParts(a)
        val vb = parseSemVerParts(b)
        val maxLen = maxOf(va.size, vb.size)
        for (i in 0 until maxLen) {
            val cmp = va.getOrElse(i) { 0 }.compareTo(vb.getOrElse(i) { 0 })
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun isRemoteVersionNewer(remoteVersion: String, currentVersion: String): Boolean {
        if (remoteVersion.isBlank()) return false
        return compareSemVer(remoteVersion, currentVersion) > 0
    }

    private fun normalizeGitHubUrl(url: String): String {
        val ghMatch = Regex("""^https?://github\.com/([^/]+)/([^/]+?)(?:\.git|/releases.*)?/?$""")
            .find(url)
        return if (ghMatch != null) {
            val owner = ghMatch.groupValues[1]
            val repo = ghMatch.groupValues[2]
            "https://api.github.com/repos/$owner/$repo/releases/latest"
        } else {
            url
        }
    }

    companion object {
        private const val KEY_UPDATE_URL = "update_url"
        private const val DEFAULT_UPDATE_URL = "https://github.com/pgbizarre/JaecooMedia"
    }
}
