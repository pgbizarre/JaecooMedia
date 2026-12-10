package com.jaecoo.installer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.jaecoo.installer.adb.AdbTcpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.TimeUnit

data class DiscoveredCar(
    val ip: String,
    val adbOpen: Boolean,
    val httpOpen: Boolean
)

data class CarTelemetry(
    val ip: String,
    val adbOpen: Boolean,
    val httpOpen: Boolean,
    val model: String = "",
    val sdk: String = "",
    val jaecooVersion: String = "",
    val isDirectOwner: Boolean = false
)

class CarProvisionClient(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    suspend fun scanWifiCars(): List<DiscoveredCar> = withContext(Dispatchers.IO) {
        val prefixes = linkedSetOf<String>()
        runCatching {
            for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                for (addr in Collections.list(ni.getInetAddresses())) {
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        val dot = host.lastIndexOf('.')
                        if (dot > 0) prefixes.add(host.substring(0, dot + 1))
                    }
                }
            }
        }
        if (prefixes.isEmpty()) return@withContext emptyList()

        coroutineScope {
            val jobs = prefixes.flatMap { prefix ->
                (1..254).map { host ->
                    async(Dispatchers.IO) {
                        val ip = "$prefix$host"
                        val adb = isPortOpen(ip, 5555, 280)
                        val http = isPortOpen(ip, 8088, 280)
                        if (adb || http) DiscoveredCar(ip, adb, http) else null
                    }
                }
            }
            jobs.awaitAll().filterNotNull()
        }
    }

    suspend fun inspectCar(ip: String): CarTelemetry = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        val adbOpen = isPortOpen(cleanIp, 5555, 500)
        val httpOpen = isPortOpen(cleanIp, 8088, 500)

        var model = ""
        var sdk = ""
        var version = ""
        var directOwner = false

        if (httpOpen) {
            runCatching {
                val req = Request.Builder().url("http://$cleanIp:8088/api/service/status").get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val j = JSONObject(resp.body?.string().orEmpty())
                        directOwner = j.optBoolean("isDirectOwner", false)
                    }
                }
            }
        }

        if (adbOpen) {
            runCatching {
                AdbTcpClient(context, cleanIp).use { adb ->
                    adb.connect()
                    model = adb.runShell("getprop ro.product.model")
                    sdk = adb.runShell("getprop ro.build.version.sdk")
                    val pkg = adb.runShell("dumpsys package com.jaecoo.media")
                    version = pkg.lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.startsWith("versionName=") }
                        ?.substringAfter("versionName=")
                        .orEmpty()
                    val policy = adb.runShell("dumpsys device_policy")
                    if (policy.contains("com.jaecoo.media")) directOwner = true
                }
            }
        }
        CarTelemetry(cleanIp, adbOpen, httpOpen, model, sdk, version, directOwner)
    }

    suspend fun installBundledJaecooMedia(
        ip: String,
        onStatus: (String) -> Unit,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val size = runCatching {
                context.assets.openFd("jaecoo-media.apk").use { it.length }
            }.getOrElse {
                context.assets.open("jaecoo-media.apk").use { input ->
                    val buf = ByteArray(65_536)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                    }
                    total
                }
            }
            pushAndInstall(
                ip = ip,
                totalSize = size,
                streamProvider = { context.assets.open("jaecoo-media.apk") },
                onStatus = onStatus,
                onProgress = onProgress
            )
        }
    }

    suspend fun installUriApk(
        ip: String,
        uri: Uri,
        onStatus: (String) -> Unit,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val size = queryFileSize(uri)
            pushAndInstall(
                ip = ip,
                totalSize = size,
                streamProvider = { context.contentResolver.openInputStream(uri) ?: error("เปิดไฟล์ APK ไม่ได้") },
                onStatus = onStatus,
                onProgress = onProgress
            )
        }
    }

    private fun pushAndInstall(
        ip: String,
        totalSize: Long,
        streamProvider: () -> InputStream,
        onStatus: (String) -> Unit,
        onProgress: (Int) -> Unit
    ): String {
        val remoteTmp = "/data/local/tmp/jaecoo_mobile_push.apk"
        AdbTcpClient(context, ip.trim()).use { adb ->
            onStatus("กำลังเชื่อมต่อ ADB Wi-Fi (${ip.trim()}:5555)...")
            adb.connect()
            onStatus("กำลังส่งไฟล์ .apk เข้าจอรถ...")
            streamProvider().use { stream ->
                adb.pushFile(remoteTmp, totalSize, stream, onProgress)
            }
            onStatus("กำลังติดตั้ง APK บนจอรถ (pm install)...")
            val installOut = adb.runShell("pm install -r -g $remoteTmp")
            adb.runShell("rm -f $remoteTmp")
            if (!installOut.contains("Success", ignoreCase = true)) {
                error("ติดตั้งไม่สำเร็จ: $installOut")
            }
            return installOut
        }
    }

    suspend fun setDeviceOwnerAndPermissions(ip: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            AdbTcpClient(context, ip.trim()).use { adb ->
                adb.connect()
                val ownerOut = adb.runShell("dpm set-device-owner com.jaecoo.media/.dhizuku.JaecooDeviceAdminReceiver")
                val overlayOut = adb.runShell("appops set com.jaecoo.media SYSTEM_ALERT_WINDOW allow")
                val usageOut = adb.runShell("appops set com.jaecoo.media GET_USAGE_STATS allow")
                val idleOut = adb.runShell("dumpsys deviceidle whitelist +com.jaecoo.media")
                buildString {
                    appendLine("Device Owner: $ownerOut")
                    appendLine("Overlay: ${overlayOut.ifBlank { "OK" }}")
                    appendLine("Usage Stats: ${usageOut.ifBlank { "OK" }}")
                    append("Battery: $idleOut")
                }
            }
        }
    }

    suspend fun runCustomShell(ip: String, command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            AdbTcpClient(context, ip.trim()).use { adb ->
                adb.connect()
                adb.runShell(command)
            }
        }
    }

    suspend fun uploadBackupZipToCar(
        ip: String,
        zipUri: Uri,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val totalSize = queryFileSize(zipUri)
            val body = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength() = totalSize
                override fun writeTo(sink: BufferedSink) {
                    val buf = ByteArray(65_536)
                    var written = 0L
                    var lastPct = -1
                    (context.contentResolver.openInputStream(zipUri) ?: error("เปิดไฟล์ .zip ไม่ได้")).use { ins ->
                        while (true) {
                            val r = ins.read(buf)
                            if (r <= 0) break
                            sink.write(buf, 0, r)
                            written += r.toLong()
                            if (totalSize > 0L) {
                                val pct = ((written * 100L) / totalSize).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            }
            val req = Request.Builder()
                .url("http://${ip.trim()}:8088/api/service/restore/upload")
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                val json = JSONObject(txt.ifBlank { "{}" })
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "HTTP ${resp.code}" })
                }
                "อัปโหลดไฟล์สำรองสำเร็จ! รถกำลังติดตั้งคืนค่าทั้งหมด"
            }
        }
    }

    suspend fun downloadLatestBackupToPhone(ip: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("http://${ip.trim()}:8088/api/service/backup/download").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ยังไม่มีไฟล์สำรองบนรถ")
                val filename = "JaecooMedia-Backup-${System.currentTimeMillis()}.zip"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val cv = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, filename)
                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val outUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                        ?: error("สร้างไฟล์ใน Downloads ไม่สำเร็จ")
                    resolver.openOutputStream(outUri)?.use { os ->
                        resp.body?.byteStream()?.copyTo(os)
                    }
                    cv.clear()
                    cv.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(outUri, cv, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    File(dir, filename).outputStream().use { os ->
                        resp.body?.byteStream()?.copyTo(os)
                    }
                }
                "บันทึกลง Downloads/$filename แล้ว"
            }
        }
    }

    private fun queryFileSize(uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0) return c.getLong(idx)
            }
        }
        return -1L
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
