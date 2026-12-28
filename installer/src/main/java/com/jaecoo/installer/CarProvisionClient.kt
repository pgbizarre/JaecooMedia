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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.Locale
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
    val adbAuthorized: Boolean = false,
    val model: String = "",
    val sdk: String = "",
    val jaecooVersion: String = "",
    val isDirectOwner: Boolean = false
)

data class MobileSvcAppItem(
    val packageName: String,
    val label: String,
    val isHidden: Boolean,
    val sizeMb: Double,
    val isCoreApp: Boolean = false
)

data class MobileServiceStatus(
    val apiRevision: Int,
    val isDirectOwner: Boolean,
    val isBusy: Boolean,
    val progressText: String,
    val statusMessage: String,
    val errorMessage: String,
    val latestBackupName: String,
    val latestBackupSizeBytes: Long,
    val latestBackupAppCount: Int,
    val userApps: List<MobileSvcAppItem>
)

data class AdbFactoryResetResult(
    val adbExecuted: Boolean,
    val removedPkgs: List<String>,
    val failedPkgs: List<String>,
    val dhizukuRemoved: Boolean,
    val jaecooRemoved: Boolean
)

data class MobileM3uProfileItem(
    val id: String,
    val name: String,
    val location: String,
    val isLocalFile: Boolean,
    val channelCount: Int,
    val updatedAt: Long
)

data class MobileMediaDeckState(
    val nowTitle: String,
    val nowSubtitle: String,
    val m3uProfiles: List<MobileM3uProfileItem>
)

class CarProvisionClient(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    private val emptyJsonBody = "{}".toRequestBody("application/json".toMediaType())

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

    suspend fun quickProbe(ip: String): DiscoveredCar = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        DiscoveredCar(
            ip = cleanIp,
            adbOpen = isPortOpen(cleanIp, 5555, 500),
            httpOpen = isPortOpen(cleanIp, 8088, 500)
        )
    }

    suspend fun inspectCar(ip: String): CarTelemetry = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        val adbOpen = isPortOpen(cleanIp, 5555, 500)
        val httpOpen = isPortOpen(cleanIp, 8088, 500)

        var adbAuthorized = false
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
                    adb.connect(10_000)
                    adbAuthorized = true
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
        CarTelemetry(cleanIp, adbOpen, httpOpen, adbAuthorized, model, sdk, version, directOwner)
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
            adb.connect(60_000)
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
                adb.connect(25_000)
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
                adb.connect(30_000)
                adb.runShell(command)
            }
        }
    }

    suspend fun launchJaecooMediaAndWaitHttp(ip: String, maxWaitSeconds: Int = 15): Boolean = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        runCatching {
            AdbTcpClient(context, cleanIp).use { adb ->
                adb.connect(15_000)
                adb.runShell("am start -n com.jaecoo.media/.MainActivity")
            }
        }
        for (i in 1..maxWaitSeconds) {
            delay(1_000L)
            if (isPortOpen(cleanIp, 8088, 400)) return@withContext true
        }
        false
    }

    suspend fun openCarApp(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            AdbTcpClient(context, cleanIp).use { adb ->
                adb.connect(12_000)
                val out = adb.runShell("am start -n com.jaecoo.media/.MainActivity")
                if (out.contains("Error", ignoreCase = true)) {
                    error(out.trim())
                }
            }
            Unit
        }
    }

    suspend fun goCarHome(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            AdbTcpClient(context, cleanIp).use { adb ->
                adb.connect(12_000)
                adb.runShell("input keyevent 3")
            }
            Unit
        }
    }

    suspend fun openCarWifiSettings(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            var adbOk = false
            var adbErr = ""
            if (isPortOpen(cleanIp, 5555, 450)) {
                val res = runCatching {
                    AdbTcpClient(context, cleanIp).use { adb ->
                        adb.connect(12_000)
                        val out = adb.runShell("am start -a android.settings.WIFI_SETTINGS")
                        if (out.contains("Error", ignoreCase = true)) error(out.trim())
                    }
                }
                adbOk = res.isSuccess
                if (res.isFailure) adbErr = res.exceptionOrNull()?.message.orEmpty()
            }
            if (!adbOk) {
                val httpRes = postServiceJson(cleanIp, "/api/system/wifi-settings", JSONObject())
                if (httpRes.isFailure) {
                    val httpErr = httpRes.exceptionOrNull()?.message.orEmpty()
                    error(adbErr.ifBlank { httpErr }.ifBlank { "Unable to open Car Wi-Fi Settings" })
                }
            }
        }
    }

    suspend fun openCarSystemSettings(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            var adbOk = false
            var adbErr = ""
            if (isPortOpen(cleanIp, 5555, 450)) {
                val res = runCatching {
                    AdbTcpClient(context, cleanIp).use { adb ->
                        adb.connect(12_000)
                        val out = adb.runShell(
                            "am start -n com.android.settings/.Settings\\\$SystemDashboardActivity || am start -a android.settings.SYSTEM_SETTINGS || am start -a android.settings.SETTINGS"
                        )
                        if (out.contains("Error", ignoreCase = true) && !out.contains("Starting:", ignoreCase = true)) {
                            error(out.trim())
                        }
                    }
                }
                adbOk = res.isSuccess
                if (res.isFailure) adbErr = res.exceptionOrNull()?.message.orEmpty()
            }
            if (!adbOk) {
                val httpRes = postServiceJson(cleanIp, "/api/system/system-settings", JSONObject())
                if (httpRes.isFailure) {
                    val httpErr = httpRes.exceptionOrNull()?.message.orEmpty()
                    error(adbErr.ifBlank { httpErr }.ifBlank { "Unable to open Car System Settings" })
                }
            }
        }
    }

    suspend fun rebootCarHeadUnit(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            var adbOk = false
            var adbErr = ""
            if (isPortOpen(cleanIp, 5555, 450)) {
                val res = runCatching {
                    AdbTcpClient(context, cleanIp).use { adb ->
                        adb.connect(12_000)
                        adb.runShell("svc power reboot || reboot")
                    }
                }
                adbOk = res.isSuccess
                if (res.isFailure) adbErr = res.exceptionOrNull()?.message.orEmpty()
            }
            if (!adbOk) {
                val httpRes = postServiceJson(cleanIp, "/api/ota/reboot", JSONObject())
                if (httpRes.isFailure) {
                    val httpErr = httpRes.exceptionOrNull()?.message.orEmpty()
                    error(adbErr.ifBlank { httpErr }.ifBlank { "Unable to reboot head unit" })
                }
            }
        }
    }

    // --- Service Center (เข้าศูนย์) HTTP + ADB Operations ---

    suspend fun fetchServiceStatus(ip: String): Result<MobileServiceStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            val req = Request.Builder().url("http://$cleanIp:8088/api/service/status").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val txt = resp.body?.string().orEmpty()
                val json = JSONObject(txt.ifBlank { "{}" })
                if (!json.optBoolean("ok", false)) {
                    error(json.optString("error").ifBlank { "ไม่สามารถอ่านสถานะเข้าศูนย์ได้" })
                }
                val appsArr = json.optJSONArray("userApps")
                val apps = buildList {
                    if (appsArr != null) {
                        for (i in 0 until appsArr.length()) {
                            val obj = appsArr.optJSONObject(i) ?: continue
                            add(
                                MobileSvcAppItem(
                                    packageName = obj.optString("packageName"),
                                    label = obj.optString("label").ifBlank { obj.optString("packageName") },
                                    isHidden = obj.optBoolean("isHidden", false),
                                    sizeMb = obj.optDouble("sizeMb", 0.0),
                                    isCoreApp = obj.optBoolean("isCoreApp", false)
                                )
                            )
                        }
                    }
                }.sortedWith(
                    compareBy<MobileSvcAppItem> {
                        when (it.packageName) {
                            "com.jaecoo.media" -> 0
                            "com.rosan.dhizuku" -> 1
                            else -> 2
                        }
                    }.thenBy { it.label.lowercase(Locale.ROOT) }
                )

                MobileServiceStatus(
                    apiRevision = json.optInt("apiRevision", 1),
                    isDirectOwner = json.optBoolean("isDirectOwner", false),
                    isBusy = json.optBoolean("isBusy", false),
                    progressText = json.optString("progressText"),
                    statusMessage = json.optString("statusMessage"),
                    errorMessage = json.optString("errorMessage"),
                    latestBackupName = json.optString("latestBackupName"),
                    latestBackupSizeBytes = json.optLong("latestBackupSizeBytes", 0L),
                    latestBackupAppCount = json.optInt("latestBackupAppCount", 0),
                    userApps = apps
                )
            }
        }
    }

    suspend fun triggerServiceBackup(ip: String, packages: Collection<String>): Result<Unit> = withContext(Dispatchers.IO) {
        postServiceJson(ip, "/api/service/backup", JSONObject().put("packages", JSONArray(packages.toList())))
    }

    suspend fun cleanForService(
        ip: String,
        mode: String,
        autoBackup: Boolean,
        packages: Collection<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("mode", mode)
            .put("autoBackup", autoBackup)
            .put("packages", JSONArray(packages.toList()))
        postServiceJson(ip, "/api/service/clean", body)
    }

    suspend fun restoreHiddenApps(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        postServiceJson(ip, "/api/service/restore/hidden", JSONObject())
    }

    suspend fun restoreLocalBackup(ip: String): Result<Unit> = withContext(Dispatchers.IO) {
        postServiceJson(ip, "/api/service/restore/local", JSONObject())
    }

    suspend fun postFactoryResetHttp(
        ip: String,
        autoBackup: Boolean,
        promptSelfDelete: Boolean,
        packages: Collection<String>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            val payload = JSONObject()
                .put("autoBackup", autoBackup)
                .put("promptSelfDelete", promptSelfDelete)
                .put("packages", JSONArray(packages.toList()))
                .toString()
            val req = Request.Builder()
                .url("http://$cleanIp:8088/api/service/factory-reset")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.code
            }
        }
    }

    suspend fun forceStopApp(ip: String, packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            if (packageName == "com.jaecoo.media") {
                error("ไม่สามารถบังคับปิด JaecooMedia ขณะเชื่อมต่ออยู่ได้")
            }
            var adbOk = false
            if (isPortOpen(cleanIp, 5555, 450)) {
                adbOk = runCatching {
                    AdbTcpClient(context, cleanIp).use { adb ->
                        adb.connect(12_000)
                        adb.runShell("am force-stop $packageName")
                    }
                    true
                }.getOrDefault(false)
            }
            if (!adbOk) {
                postServiceJson(
                    cleanIp,
                    "/api/service/app/stop",
                    JSONObject().put("packageName", packageName)
                ).getOrThrow()
            }
        }
    }

    suspend fun uninstallSingleApp(ip: String, packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            if (packageName == "com.jaecoo.media") {
                error("JaecooMedia ใช้ปุ่ม 'คืนรถเดิม 100%' เพื่อล้างสิทธิ์และถอนการติดตั้งครับ")
            }
            val adbReady = isPortOpen(cleanIp, 5555, 450)
            var handledViaAdb = false
            if (adbReady) {
                runCatching {
                    AdbTcpClient(context, cleanIp).use { adb ->
                        adb.connect(20_000)
                        val systemPkgs = adbListPackagesByFlag(adb, "-s")
                        val blocked = systemPkgs.contains(packageName) ||
                            isReservedCarOrSystemPackage(packageName) ||
                            !adbIsUserDataPackagePath(adb, packageName)
                        if (blocked) {
                            error("ไม่อนุญาตให้ลบแอประบบหรือแอปที่ติดมากับตัวรถ ($packageName)")
                        }
                        val out = adb.runShell("pm uninstall $packageName")
                        if (!out.contains("Success", ignoreCase = true)) {
                            error(out.ifBlank { "pm uninstall failed" })
                        }
                        handledViaAdb = true
                    }
                }.onFailure { err ->
                    // If explicitly blocked as system app, propagate immediately
                    if (err.message?.contains("ไม่อนุญาตให้ลบ") == true) throw err
                }
            }
            if (!handledViaAdb) {
                postServiceJson(
                    cleanIp,
                    "/api/service/app/uninstall",
                    JSONObject().put("packageName", packageName)
                ).getOrThrow()
            }
        }
    }

    suspend fun runAdbFactoryResetCleanup(
        ip: String,
        selectedPackages: Set<String>,
        onStatus: (String) -> Unit
    ): AdbFactoryResetResult = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        val removedPkgs = mutableListOf<String>()
        val failedPkgs = mutableListOf<String>()
        var dhizukuRemoved = false
        var jaecooRemoved = false

        if (!isPortOpen(cleanIp, 5555, 500)) {
            return@withContext AdbFactoryResetResult(false, removedPkgs, failedPkgs, false, false)
        }

        val adbSuccess = runCatching {
            AdbTcpClient(context, cleanIp).use { adb ->
                adb.connect(45_000)
                onStatus("4/5 กำลังเปิดแสดงแอประบบเดิมและตรวจสอบแอปเสริม...")

                val disabled = adbListPackagesByFlag(adb, "-d")
                for (pkg in disabled) {
                    if (pkg != "com.jaecoo.media" && pkg != "com.rosan.dhizuku") {
                        adb.runShell("pm enable $pkg")
                    }
                }

                val systemPkgs = adbListPackagesByFlag(adb, "-s")
                val thirdParty = adbListPackagesByFlag(adb, "-3")

                val safeUserTargets = thirdParty.filter { pkg ->
                    pkg != "com.jaecoo.media" &&
                        pkg != "com.rosan.dhizuku" &&
                        !systemPkgs.contains(pkg) &&
                        !isReservedCarOrSystemPackage(pkg) &&
                        adbIsUserDataPackagePath(adb, pkg) &&
                        (selectedPackages.isEmpty() || pkg in selectedPackages)
                }.sorted()

                safeUserTargets.forEachIndexed { idx, pkg ->
                    onStatus("4/5 กำลังลบแอปเสริม (${idx + 1}/${safeUserTargets.size}): $pkg...")
                    val out = adb.runShell("pm uninstall $pkg")
                    if (out.contains("Success", ignoreCase = true)) {
                        removedPkgs.add(pkg)
                    } else {
                        failedPkgs.add(pkg)
                    }
                }

                if ("com.rosan.dhizuku" in thirdParty &&
                    !systemPkgs.contains("com.rosan.dhizuku") &&
                    adbIsUserDataPackagePath(adb, "com.rosan.dhizuku")
                ) {
                    onStatus("5/5 กำลังลบ Dhizuku...")
                    val dOut = adb.runShell("pm uninstall com.rosan.dhizuku")
                    dhizukuRemoved = dOut.contains("Success", ignoreCase = true)
                    if (!dhizukuRemoved) failedPkgs.add("com.rosan.dhizuku")
                } else {
                    dhizukuRemoved = "com.rosan.dhizuku" !in thirdParty
                }

                if ("com.jaecoo.media" in thirdParty &&
                    adbIsUserDataPackagePath(adb, "com.jaecoo.media")
                ) {
                    onStatus("5/5 กำลังลบ JaecooMedia ออกจากจอรถ...")
                    delay(800L)
                    var jOut = adb.runShell("pm uninstall com.jaecoo.media")
                    if (!jOut.contains("Success", ignoreCase = true)) {
                        delay(1_500L)
                        jOut = adb.runShell("pm uninstall com.jaecoo.media")
                    }
                    jaecooRemoved = jOut.contains("Success", ignoreCase = true)
                    if (!jaecooRemoved) failedPkgs.add("com.jaecoo.media")
                } else {
                    jaecooRemoved = "com.jaecoo.media" !in thirdParty
                }

                adb.runShell("input keyevent 3")
            }
            true
        }.getOrDefault(false)

        AdbFactoryResetResult(
            adbExecuted = adbSuccess,
            removedPkgs = removedPkgs,
            failedPkgs = failedPkgs,
            dhizukuRemoved = dhizukuRemoved,
            jaecooRemoved = jaecooRemoved
        )
    }

    // --- M3U & Media Deck Operations ---

    suspend fun fetchMediaState(ip: String): Result<MobileMediaDeckState> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            val req = Request.Builder().url("http://$cleanIp:8088/api/state").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val txt = resp.body?.string().orEmpty()
                val json = JSONObject(txt.ifBlank { "{}" })
                val media = json.optJSONObject("activeMedia")
                val title = media?.optString("title")?.takeIf { it.isNotBlank() } ?: "ยังไม่ได้เล่นสื่อ"
                val sub = media?.optString("subtitle")?.takeIf { it.isNotBlank() } ?: "เชื่อมต่อ WIFI :8088 แล้ว"
                val profArr = json.optJSONArray("profiles") ?: JSONArray()
                val profiles = buildList {
                    for (i in 0 until profArr.length()) {
                        val o = profArr.optJSONObject(i) ?: continue
                        add(
                            MobileM3uProfileItem(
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
                MobileMediaDeckState(title, sub, profiles)
            }
        }
    }

    suspend fun postMediaPlayerAction(ip: String, path: String, jsonBody: JSONObject = JSONObject()): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            val bodyStr = jsonBody.toString()
            val reqBody = if (bodyStr == "{}") emptyJsonBody else bodyStr.toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("http://$cleanIp:8088$path")
                .post(reqBody)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                val j = JSONObject(txt.ifBlank { "{}" })
                if (!resp.isSuccessful || (j.has("ok") && !j.optBoolean("ok", false))) {
                    error(j.optString("error").ifBlank { "HTTP ${resp.code}" })
                }
            }
        }
    }

    suspend fun pushM3uProfile(ip: String, name: String, url: String): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("name", name.trim()).put("url", url.trim())
        postServiceJson(ip, "/api/m3u/profile/add", body)
    }

    suspend fun importM3uFromUri(ip: String, name: String, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("เปิดไฟล์ .m3u ไม่ได้")
            if (content.isBlank()) error("ไฟล์ M3U ว่างเปล่า")
            val displayName = queryDisplayName(uri).substringBeforeLast('.')
            val finalName = name.trim().ifBlank { displayName.ifBlank { "Imported M3U" } }
            val body = JSONObject().put("name", finalName).put("content", content)
            postServiceJson(ip, "/api/m3u/profile/importText", body).getOrThrow()
            finalName
        }
    }

    suspend fun updateM3uProfile(ip: String, profileId: String, name: String, location: String): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("profileId", profileId)
            .put("name", name.trim())
            .put("location", location.trim())
        postServiceJson(ip, "/api/m3u/profile/update", body)
    }

    suspend fun refreshM3uProfile(ip: String, profileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("profileId", profileId)
        postServiceJson(ip, "/api/m3u/profile/refresh", body)
    }

    suspend fun deleteM3uProfile(ip: String, profileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = ip.trim()
            val req = Request.Builder()
                .url("http://$cleanIp:8088/api/m3u/profile/delete")
                .post(JSONObject().put("profileId", profileId).toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx).orEmpty()
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    private fun postServiceJson(ip: String, path: String, jsonBody: JSONObject): Result<Unit> = runCatching {
        val cleanIp = ip.trim()
        val bodyStr = jsonBody.toString()
        val reqBody = if (bodyStr == "{}") emptyJsonBody else bodyStr.toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("http://$cleanIp:8088$path")
            .post(reqBody)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val txt = resp.body?.string().orEmpty()
            val j = JSONObject(txt.ifBlank { "{}" })
            if (!resp.isSuccessful || !j.optBoolean("ok", false)) {
                error(j.optString("error").ifBlank { "HTTP ${resp.code}" })
            }
        }
    }

    private fun adbListPackagesByFlag(adb: AdbTcpClient, flag: String): Set<String> {
        val out = adb.runShell("pm list packages $flag")
        val set = linkedSetOf<String>()
        for (line in out.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("package:")) {
                val pkg = t.removePrefix("package:").trim()
                if (pkg.isNotEmpty()) set.add(pkg)
            }
        }
        return set
    }

    private fun adbIsUserDataPackagePath(adb: AdbTcpClient, packageName: String): Boolean {
        val out = adb.runShell("pm path $packageName")
        if (out.isBlank()) return false
        var hasDataApp = false
        for (line in out.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("package:")) {
                val path = t.removePrefix("package:").trim()
                if (path.startsWith("/system/") || path.startsWith("/vendor/") ||
                    path.startsWith("/product/") || path.startsWith("/system_ext/") ||
                    path.startsWith("/oem/") || path.startsWith("/odm/")
                ) {
                    return false
                }
                if (path.startsWith("/data/app")) {
                    hasDataApp = true
                }
            }
        }
        return hasDataApp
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

    suspend fun downloadLatestBackupToPhone(
        ip: String,
        onProgress: ((Int, Long, Long) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("http://${ip.trim()}:8088/api/service/backup/download").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ยังไม่มีไฟล์สำรองบนรถ")
                val body = resp.body ?: error("ไม่ได้รับข้อมูลไฟล์จากรถ")
                val totalBytes = body.contentLength()
                val disp = resp.header("Content-Disposition").orEmpty()
                val parsedName = Regex("""filename="([^"]+)"""").find(disp)?.groupValues?.getOrNull(1).orEmpty()
                val filename = parsedName.ifBlank { "JaecooMedia-Backup-${System.currentTimeMillis()}.zip" }

                var written = 0L
                val buf = ByteArray(65_536)
                var lastPct = -1

                fun copyWithProgress(ins: InputStream, os: java.io.OutputStream) {
                    ins.use { input ->
                        os.use { out ->
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                written += r.toLong()
                                if (totalBytes > 0L) {
                                    val pct = ((written * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastPct || written == totalBytes) {
                                        lastPct = pct
                                        onProgress?.invoke(pct, written, totalBytes)
                                    }
                                }
                            }
                            out.flush()
                        }
                    }
                }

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
                    val os = resolver.openOutputStream(outUri) ?: error("เปิดปลายทาง Downloads ไม่ได้")
                    copyWithProgress(body.byteStream(), os)
                    cv.clear()
                    cv.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(outUri, cv, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    copyWithProgress(body.byteStream(), File(dir, filename).outputStream())
                }
                if (written <= 0L) error("ไฟล์สำรองว่างเปล่า (0 bytes)")
                "Downloads/$filename"
            }
        }
    }

    // --- System-Mod Google Maps + microG + WebView (/system) ---

    data class MobileSystemModStatus(
        val adbOnline: Boolean,
        val rootReady: Boolean,
        val systemWritable: Boolean,
        val webviewFeaturePresent: Boolean,
        val modInstalled: Boolean,
        val verityMode: String,
        val systemFreeSpace: String,
        val installedPaths: List<String>,
        val summary: String
    )

    data class MobileSystemModResult(
        val ok: Boolean,
        val message: String,
        val needsReboot: Boolean = false
    )

    private suspend fun connectRootAdb(ip: String): Pair<AdbTcpClient, Boolean> {
        val cleanIp = ip.trim()
        val adb = AdbTcpClient(context, cleanIp)
        adb.connect(25_000)
        val idBefore = adb.runShell("id")
        if (idBefore.contains("uid=0(")) return adb to true

        val rootOut = runCatching { adb.runService("root:") }.getOrDefault("")
        adb.close()
        delay(1_400L)

        val adb2 = AdbTcpClient(context, cleanIp)
        adb2.connect(25_000)
        val idAfter = adb2.runShell("id")
        val ok = idAfter.contains("uid=0(") || rootOut.contains("already running as root", ignoreCase = true)
        return adb2 to ok
    }

    suspend fun checkSystemModCapability(ip: String): MobileSystemModStatus = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        if (!isPortOpen(cleanIp, 5555, 600)) {
            return@withContext MobileSystemModStatus(
                adbOnline = false, rootReady = false, systemWritable = false,
                webviewFeaturePresent = false, modInstalled = false,
                verityMode = "", systemFreeSpace = "", installedPaths = emptyList(),
                summary = "ยังไม่ได้เชื่อมต่อ ADB :5555"
            )
        }
        runCatching {
            val (adb, rootReady) = connectRootAdb(cleanIp)
            adb.use { client ->
                val verity = client.runShell("getprop ro.boot.veritymode").trim().ifBlank { "unknown" }
                val dfOut = client.runShell("df -h /system | tail -n 1").trim()
                val freeSpace = dfOut.split(Regex("\\s+")).getOrNull(3).orEmpty()
                val webviewFeature = client.runShell("pm list features | grep android.software.webview")
                    .contains("android.software.webview")

                var systemWritable = false
                if (rootReady) {
                    runCatching { client.runService("remount:") }
                    val rwOut = client.runShell(
                        "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null; " +
                            "(touch /system/etc/.jaecoo_rw_chk && rm -f /system/etc/.jaecoo_rw_chk && echo RW_OK) || echo RW_FAIL"
                    )
                    systemWritable = rwOut.contains("RW_OK")
                }

                val manifestCheck = client.runShell(
                    "if [ -f $SYSMOD_MANIFEST_PATH ]; then cat $SYSMOD_MANIFEST_PATH; fi; " +
                        "for p in /system/app/JaecooWebView /system/priv-app/JaecooMicroGCore /system/priv-app/JaecooMicroGProxy " +
                        "/system/etc/permissions/android.software.webview.xml /system/etc/permissions/privapp-permissions-jaecoo-microg.xml; " +
                        "do [ -e \"\$p\" ] && echo \"\$p\"; done"
                )
                val foundPaths = manifestCheck.lines().map { it.trim() }.filter { it.startsWith("/system/") }.distinct()
                val modInstalled = foundPaths.isNotEmpty()
                val summary = when {
                    !rootReady -> "ADB Root ยังไม่ผ่าน (adbd ไม่รองรับสิทธิ์ root)"
                    !systemWritable -> "ได้สิทธิ์ Root แล้ว แต่ /system ยังเป็น Read-Only (verity=$verity) — ลองกดปลด dm-verity แล้วรีสตาร์ท"
                    else -> buildString {
                        append("พร้อมใช้งาน Root + /system RW")
                        if (freeSpace.isNotBlank()) append(" (ว่าง $freeSpace)")
                        append(if (webviewFeature) " • WebView Feature เปิดแล้ว" else " • ยังไม่มี WebView Feature")
                        if (modInstalled) append(" • พบไฟล์ System Mod ติดตั้งอยู่")
                    }
                }
                MobileSystemModStatus(
                    adbOnline = true,
                    rootReady = rootReady,
                    systemWritable = systemWritable,
                    webviewFeaturePresent = webviewFeature,
                    modInstalled = modInstalled,
                    verityMode = verity,
                    systemFreeSpace = freeSpace,
                    installedPaths = foundPaths,
                    summary = summary
                )
            }
        }.getOrElse { err ->
            MobileSystemModStatus(
                adbOnline = false, rootReady = false, systemWritable = false,
                webviewFeaturePresent = false, modInstalled = false,
                verityMode = "", systemFreeSpace = "", installedPaths = emptyList(),
                summary = "ตรวจสอบไม่สำเร็จ: ${err.message}"
            )
        }
    }

    suspend fun disableVerityAndReboot(ip: String): MobileSystemModResult = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        if (!isPortOpen(cleanIp, 5555, 600)) {
            return@withContext MobileSystemModResult(false, "ยังไม่ได้เชื่อมต่อ ADB :5555")
        }
        runCatching {
            val (adb, rootReady) = connectRootAdb(cleanIp)
            adb.use { client ->
                if (!rootReady) return@withContext MobileSystemModResult(false, "ไม่สามารถขอสิทธิ์ adb root ได้")
                val dis = runCatching { client.runService("disable-verity:") }.getOrDefault("")
                client.runShell("reboot")
                MobileSystemModResult(true, "สั่ง disable-verity ($dis) และรีสตาร์ทจอรถแล้ว รอจอรถเปิดใหม่แล้วค่อยเชื่อมต่ออีกครั้ง", needsReboot = true)
            }
        }.getOrElse { err ->
            MobileSystemModResult(false, "disable-verity ไม่สำเร็จ: ${err.message}")
        }
    }

    private fun pushUriToSystem(adb: AdbTcpClient, uri: Uri, remotePath: String, onProgress: (Int) -> Unit) {
        val totalSize = queryFileSize(uri)
        val tmpPath = "/data/local/tmp/jaecoo_sysmod_stage.tmp"
        context.contentResolver.openInputStream(uri)?.use { stream ->
            adb.pushFile(tmpPath, totalSize, stream, onProgress)
        } ?: error("ไม่สามารถเปิดไฟล์จากมือถือได้")
        val mvOut = adb.runShell("cp -f $tmpPath $remotePath && rm -f $tmpPath && chmod 0644 $remotePath && echo OK")
        if (!mvOut.contains("OK")) error("คัดลอกไปยัง $remotePath ไม่สำเร็จ: $mvOut")
    }

    private fun pushTextToSystem(adb: AdbTcpClient, text: String, remotePath: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val tmpPath = "/data/local/tmp/jaecoo_sysmod_txt.tmp"
        adb.pushFile(tmpPath, bytes.size.toLong(), bytes.inputStream()) {}
        val mvOut = adb.runShell("cp -f $tmpPath $remotePath && rm -f $tmpPath && chmod 0644 $remotePath && echo OK")
        if (!mvOut.contains("OK")) error("เขียนไฟล์ $remotePath ไม่สำเร็จ: $mvOut")
    }

    suspend fun installSystemGoogleMapsSuite(
        ip: String,
        webviewUri: Uri?,
        microGCoreUri: Uri?,
        microGProxyUri: Uri?,
        gmapsUri: Uri?,
        rebootAfter: Boolean,
        onStatus: (String) -> Unit
    ): MobileSystemModResult = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        if (webviewUri == null && microGCoreUri == null && microGProxyUri == null && gmapsUri == null) {
            return@withContext MobileSystemModResult(false, "กรุณาเลือกไฟล์ .apk อย่างน้อย 1 ไฟล์")
        }
        if (!isPortOpen(cleanIp, 5555, 600)) {
            return@withContext MobileSystemModResult(false, "ยังไม่ได้เชื่อมต่อ ADB :5555")
        }
        runCatching {
            onStatus("กำลังขอสิทธิ์ Root และ remount /system...")
            val (adb, rootReady) = connectRootAdb(cleanIp)
            adb.use { client ->
                if (!rootReady) return@withContext MobileSystemModResult(false, "ไม่สามารถขอสิทธิ์ adb root ได้")
                runCatching { client.runService("remount:") }
                val rwOut = client.runShell(
                    "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null; " +
                        "(touch /system/etc/.jaecoo_rw_chk && rm -f /system/etc/.jaecoo_rw_chk && echo RW_OK) || echo RW_FAIL"
                )
                if (!rwOut.contains("RW_OK")) {
                    return@withContext MobileSystemModResult(false, "mount /system แบบเขียน (RW) ไม่สำเร็จ — กรุณากด 'ปลด dm-verity + รีสตาร์ท' ก่อน")
                }

                val tracked = mutableListOf<String>()
                if (webviewUri != null) {
                    onStatus("กำลังติดตั้ง System WebView ลง /system/app...")
                    client.runShell("mkdir -p /system/app/JaecooWebView /system/etc/permissions && chmod 0755 /system/app/JaecooWebView")
                    pushUriToSystem(client, webviewUri, "/system/app/JaecooWebView/JaecooWebView.apk") { pct ->
                        onStatus("กำลังส่ง WebView.apk • $pct%")
                    }
                    tracked.add("/system/app/JaecooWebView")

                    val webviewXml = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <permissions>
                            <feature name="android.software.webview" />
                        </permissions>
                    """.trimIndent() + "\n"
                    pushTextToSystem(client, webviewXml, "/system/etc/permissions/android.software.webview.xml")
                    tracked.add("/system/etc/permissions/android.software.webview.xml")
                }

                if (microGCoreUri != null) {
                    onStatus("กำลังติดตั้ง microG Services ลง /system/priv-app...")
                    client.runShell("mkdir -p /system/priv-app/JaecooMicroGCore && chmod 0755 /system/priv-app/JaecooMicroGCore")
                    pushUriToSystem(client, microGCoreUri, "/system/priv-app/JaecooMicroGCore/JaecooMicroGCore.apk") { pct ->
                        onStatus("กำลังส่ง microG Services.apk • $pct%")
                    }
                    tracked.add("/system/priv-app/JaecooMicroGCore")
                }

                if (microGProxyUri != null) {
                    onStatus("กำลังติดตั้ง microG Companion ลง /system/priv-app...")
                    client.runShell("mkdir -p /system/priv-app/JaecooMicroGProxy && chmod 0755 /system/priv-app/JaecooMicroGProxy")
                    pushUriToSystem(client, microGProxyUri, "/system/priv-app/JaecooMicroGProxy/JaecooMicroGProxy.apk") { pct ->
                        onStatus("กำลังส่ง microG Companion.apk • $pct%")
                    }
                    tracked.add("/system/priv-app/JaecooMicroGProxy")
                }

                if (microGCoreUri != null || microGProxyUri != null) {
                    val privXml = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <permissions>
                            <privapp-permissions package="com.google.android.gms">
                                <permission name="android.permission.FAKE_PACKAGE_SIGNATURE" />
                                <permission name="android.permission.INSTALL_LOCATION_PROVIDER" />
                                <permission name="android.permission.ACCESS_BACKGROUND_LOCATION" />
                                <permission name="android.permission.UPDATE_APP_OPS_STATS" />
                                <permission name="android.permission.READ_DEVICE_CONFIG" />
                            </privapp-permissions>
                            <privapp-permissions package="com.android.vending">
                                <permission name="android.permission.FAKE_PACKAGE_SIGNATURE" />
                            </privapp-permissions>
                        </permissions>
                    """.trimIndent() + "\n"
                    pushTextToSystem(client, privXml, "/system/etc/permissions/privapp-permissions-jaecoo-microg.xml")
                    tracked.add("/system/etc/permissions/privapp-permissions-jaecoo-microg.xml")
                }

                if (tracked.isNotEmpty()) {
                    tracked.add(SYSMOD_MANIFEST_PATH)
                    pushTextToSystem(client, tracked.joinToString("\n") + "\n", SYSMOD_MANIFEST_PATH)
                }

                if (gmapsUri != null) {
                    onStatus("กำลังติดตั้ง Google Maps APK...")
                    val total = queryFileSize(gmapsUri)
                    val remoteTmp = "/data/local/tmp/jaecoo_gmaps_install.apk"
                    context.contentResolver.openInputStream(gmapsUri)?.use { stream ->
                        client.pushFile(remoteTmp, total, stream) { pct ->
                            onStatus("กำลังส่ง Google Maps.apk • $pct%")
                        }
                    } ?: error("ไม่สามารถเปิดไฟล์ Google Maps.apk ได้")
                    val instOut = client.runShell("pm install -r -g $remoteTmp")
                    client.runShell("rm -f $remoteTmp")
                    if (!instOut.contains("Success", ignoreCase = true)) {
                        return@withContext MobileSystemModResult(false, "ลงไฟล์ระบบสำเร็จ แต่ติดตั้ง Google Maps.apk ไม่ผ่าน: $instOut", needsReboot = true)
                    }
                }

                client.runShell("sync")
                if (rebootAfter) {
                    onStatus("กำลังรีสตาร์ทจอรถ...")
                    client.runShell("reboot")
                }
                MobileSystemModResult(
                    ok = true,
                    message = "ติดตั้ง System WebView + microG + Google Maps เรียบร้อยแล้ว" +
                        if (rebootAfter) " (กำลังรีสตาร์ทจอรถ)" else " (กรุณารีสตาร์ทจอรถ 1 ครั้ง)",
                    needsReboot = !rebootAfter
                )
            }
        }.getOrElse { err ->
            MobileSystemModResult(false, "ติดตั้งไม่สำเร็จ: ${err.message}")
        }
    }

    suspend fun restoreSystemGoogleMapsSuite(
        ip: String,
        rebootAfter: Boolean,
        onStatus: (String) -> Unit
    ): MobileSystemModResult = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        if (!isPortOpen(cleanIp, 5555, 600)) {
            return@withContext MobileSystemModResult(false, "ยังไม่ได้เชื่อมต่อ ADB :5555")
        }
        runCatching {
            onStatus("กำลังขอสิทธิ์ Root เพื่อล้างไฟล์ /system ที่เพิ่มไว้...")
            val (adb, rootReady) = connectRootAdb(cleanIp)
            adb.use { client ->
                if (!rootReady) return@withContext MobileSystemModResult(false, "ไม่สามารถขอสิทธิ์ adb root ได้")
                runCatching { client.runService("remount:") }
                val rwOut = client.runShell(
                    "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null; " +
                        "(touch /system/etc/.jaecoo_rw_chk && rm -f /system/etc/.jaecoo_rw_chk && echo RW_OK) || echo RW_FAIL"
                )
                if (!rwOut.contains("RW_OK")) {
                    return@withContext MobileSystemModResult(false, "mount /system แบบเขียน (RW) ไม่สำเร็จ")
                }

                client.runShell(
                    "if [ -f $SYSMOD_MANIFEST_PATH ]; then " +
                        "while IFS= read -r p; do [ -n \"\$p\" ] && rm -rf \"\$p\"; done < $SYSMOD_MANIFEST_PATH; fi; " +
                        "rm -rf /system/app/JaecooWebView /system/priv-app/JaecooMicroGCore /system/priv-app/JaecooMicroGProxy " +
                        "/system/etc/permissions/android.software.webview.xml /system/etc/permissions/privapp-permissions-jaecoo-microg.xml " +
                        "$SYSMOD_MANIFEST_PATH; sync"
                )
                for (pkg in listOf("com.google.android.apps.maps", "com.google.android.gms", "com.android.vending", "com.google.android.webview")) {
                    runCatching { client.runShell("pm uninstall $pkg") }
                }
                if (rebootAfter) {
                    client.runShell("reboot")
                }
                MobileSystemModResult(
                    ok = true,
                    message = "ถอน System WebView / microG และ Google Maps ออกจาก /system เรียบร้อยแล้ว" +
                        if (rebootAfter) " (กำลังรีสตาร์ทจอรถ)" else " (แนะนำรีสตาร์ทจอรถ 1 ครั้งก่อนเข้าศูนย์)",
                    needsReboot = !rebootAfter
                )
            }
        }.getOrElse { err ->
            MobileSystemModResult(false, "คืนค่า /system ไม่สำเร็จ: ${err.message}")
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
            Socket().use { sock ->
                sock.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val SYSMOD_MANIFEST_PATH = "/system/etc/jaecoo_sysmod.manifest"

        fun isReservedCarOrSystemPackage(pkg: String): Boolean {
            if (pkg.isBlank()) return true
            return pkg == "android" ||
                pkg == "com.android.car" ||
                pkg.startsWith("com.android.car.") ||
                pkg.startsWith("com.android.systemui") ||
                pkg.startsWith("com.android.settings") ||
                pkg.startsWith("com.android.providers.") ||
                pkg.startsWith("com.android.packageinstaller") ||
                pkg.startsWith("com.google.android.packageinstaller") ||
                pkg.startsWith("com.android.permissioncontroller") ||
                pkg.startsWith("com.android.shell") ||
                pkg.startsWith("com.android.vending") ||
                pkg.startsWith("com.google.android.gms") ||
                pkg.startsWith("com.google.android.gsf") ||
                pkg.startsWith("com.chery.") ||
                pkg.startsWith("com.jaecoo.car") ||
                pkg.startsWith("com.omoda.") ||
                pkg.startsWith("com.desay") ||
                pkg.startsWith("com.flyaudio")
        }
    }
}
