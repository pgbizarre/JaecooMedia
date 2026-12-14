package com.jaecoo.media.dhizuku

import android.annotation.SuppressLint
import android.app.Application
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.annotation.Keep
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@Keep
class DhizukuDeviceService : IDhizukuDeviceService.Stub {

    private val ownerContext: Context

    constructor(context: Context) : super() {
        ownerContext = context
    }

    constructor() : super() {
        ownerContext = resolveApplicationContext()
    }

    private fun resolveApplicationContext(): Context {
        val app = Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication")
            .invoke(null) as? Application
        return app ?: error("Cannot resolve Dhizuku Application context")
    }

    private fun dpm(): DevicePolicyManager =
        ownerContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private fun resolveAdminComponent(dpm: DevicePolicyManager): ComponentName {
        val pkg = ownerContext.packageName
        val active = dpm.activeAdmins?.firstOrNull { it.packageName == pkg }
        if (active != null) return active
        return ComponentName(pkg, "com.rosan.dhizuku.server.DhizukuDAReceiver")
    }

    override fun ping(): Boolean = true

    override fun getHiddenPackages(packages: Array<String>): Array<String> {
        return try {
            val dpm = dpm()
            val admin = resolveAdminComponent(dpm)
            packages.filter { pkg ->
                runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)
            }.toTypedArray()
        } catch (_: Throwable) {
            emptyArray()
        }
    }

    override fun setPackageHidden(packageName: String, hidden: Boolean): String {
        return try {
            val dpm = dpm()
            val admin = resolveAdminComponent(dpm)
            val ok = dpm.setApplicationHidden(admin, packageName, hidden)
            if (!hidden) {
                runCatching { dpm.enableSystemApp(admin, packageName) }
                runCatching {
                    ownerContext.packageManager.setApplicationEnabledSetting(
                        packageName,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        0
                    )
                }
            }
            if (ok) "OK" else "ERR:ระบบไม่อนุญาตให้เปลี่ยนสถานะ $packageName"
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }

    override fun stopPackage(packageName: String): String {
        return try {
            val dpm = dpm()
            val admin = resolveAdminComponent(dpm)
            val failedOnSuspend = dpm.setPackagesSuspended(admin, arrayOf(packageName), true)
            if (failedOnSuspend.contains(packageName)) {
                return "ERR:ระบบไม่อนุญาตให้หยุดแอป $packageName"
            }
            Thread.sleep(250)
            dpm.setPackagesSuspended(admin, arrayOf(packageName), false)
            "OK"
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }

    override fun installApkFromFd(pfd: ParcelFileDescriptor, size: Long, selfPackage: String): String {
        val packageInstaller = ownerContext.packageManager.packageInstaller
        val handler = Handler(Looper.getMainLooper())
        val latch = CountDownLatch(1)
        var installSuccess = false
        var createdSessionId = -1

        val callback = object : PackageInstaller.SessionCallback() {
            override fun onCreated(sessionId: Int) = Unit
            override fun onBadgingChanged(sessionId: Int) = Unit
            override fun onActiveChanged(sessionId: Int, active: Boolean) = Unit
            override fun onProgressChanged(sessionId: Int, progress: Float) = Unit
            override fun onFinished(sessionId: Int, success: Boolean) {
                if (sessionId == createdSessionId) {
                    installSuccess = success
                    latch.countDown()
                }
            }
        }

        return try {
            packageInstaller.registerSessionCallback(callback, handler)
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            createdSessionId = packageInstaller.createSession(params)

            packageInstaller.openSession(createdSessionId).use { session ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    session.openWrite("jaecoo_dhizuku_update", 0, size).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val intent = Intent("com.jaecoo.media.DHIZUKU_INSTALL_STATUS").apply {
                    setPackage(ownerContext.packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    ownerContext,
                    createdSessionId,
                    intent,
                    flags
                )
                session.commit(pendingIntent.intentSender)
            }

            val completed = latch.await(30, TimeUnit.SECONDS)
            if (installSuccess) {
                if (selfPackage.isNotBlank()) {
                    runCatching {
                        val dpm = dpm()
                        val admin = resolveAdminComponent(dpm)
                        dpm.setApplicationHidden(admin, selfPackage, false)
                    }
                    Thread.sleep(500)
                    runCatching {
                        val launch = ownerContext.packageManager.getLaunchIntentForPackage(selfPackage)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            ownerContext.startActivity(launch)
                        }
                    }
                }
                "OK"
            } else if (!completed) {
                "OK:Pending"
            } else {
                "ERR:ติดตั้งไม่สำเร็จ (Device Owner Session failed)"
            }
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        } finally {
            runCatching { packageInstaller.unregisterSessionCallback(callback) }
        }
    }

    @Suppress("DEPRECATION")
    override fun setWifiEnabled(enable: Boolean): String {
        return try {
            val wm = ownerContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ok = wm.setWifiEnabled(enable)
            if (enable) {
                runCatching {
                    val dpm = dpm()
                    val admin = resolveAdminComponent(dpm)
                    dpm.setGlobalSetting(admin, Settings.Global.WIFI_SLEEP_POLICY, "2")
                }
            }
            if (ok) "OK" else "ERR:ระบบรถไม่อนุญาตให้เปลี่ยนสถานะ Wi-Fi"
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun connectWifi(ssid: String, security: String, password: String): String {
        if (ssid.isBlank()) return "ERR:กรุณาระบุชื่อ Wi-Fi (SSID)"
        return try {
            val wm = ownerContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) {
                wm.setWifiEnabled(true)
            }

            // Legacy WifiConfiguration (exempt for Device Owner on many Android versions)
            val legacyAdded = runCatching {
                val cfg = WifiConfiguration().apply {
                    SSID = "\"$ssid\""
                    when (security.lowercase()) {
                        "open" -> allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                        else -> preSharedKey = "\"$password\""
                    }
                }
                val netId = wm.addNetwork(cfg)
                if (netId != -1) {
                    wm.disconnect()
                    wm.enableNetwork(netId, true)
                    wm.reconnect()
                } else false
            }.getOrDefault(false)

            // Modern Android 10+ WifiNetworkSuggestion
            var suggestionCode = WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_INTERNAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
                when (security.lowercase()) {
                    "open" -> Unit
                    "wpa3" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        builder.setWpa3Passphrase(password)
                    }
                    else -> builder.setWpa2Passphrase(password)
                }
                val list = listOf(builder.build())
                runCatching { wm.removeNetworkSuggestions(list) }
                suggestionCode = wm.addNetworkSuggestions(list)
            }

            if (legacyAdded || suggestionCode == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                "OK"
            } else {
                "ERR:ส่งคำสั่งเชื่อมต่อไม่สำเร็จ (code=$suggestionCode)"
            }
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun getWifiStatus(): String {
        return try {
            val wm = ownerContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val enabled = wm.isWifiEnabled
            val ssid = wm.connectionInfo?.ssid?.trim('"')?.takeIf {
                it.isNotBlank() && it != "<unknown ssid>"
            }.orEmpty()
            val rssi = wm.connectionInfo?.rssi ?: -127
            "$enabled|$ssid|$rssi"
        } catch (_: Throwable) {
            ""
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun getScanResults(): String {
        return try {
            val wm = ownerContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            runCatching { wm.startScan() }
            val results = wm.scanResults.orEmpty()
            results
                .filter { !it.SSID.isNullOrBlank() }
                .groupBy { it.SSID }
                .values
                .mapNotNull { list -> list.maxByOrNull { it.level } }
                .sortedByDescending { it.level }
                .joinToString("\n") { sr ->
                    val caps = sr.capabilities.orEmpty().uppercase()
                    val sec = when {
                        caps.contains("SAE") || caps.contains("WPA3") -> "wpa3"
                        caps.contains("WPA") || caps.contains("PSK") -> "wpa2"
                        else -> "open"
                    }
                    "${sr.SSID}\t${sr.level}\t${sr.frequency}\t$sec"
                }
        } catch (_: Throwable) {
            ""
        }
    }

    override fun refreshHomeState(selfPackage: String): String {
        return try {
            val dpm = dpm()
            val admin = resolveAdminComponent(dpm)
            if (selfPackage.isNotBlank()) {
                runCatching { dpm.setApplicationHidden(admin, selfPackage, false) }
                runCatching { dpm.setPackagesSuspended(admin, arrayOf(selfPackage), false) }
            }
            val res = com.jaecoo.media.data.OtaPostUpdateHelper.restartHomeLaunchersWithDpm(
                context = ownerContext,
                dpm = dpm,
                admin = admin,
                extraSkip = selfPackage
            )
            Thread.sleep(250L)
            com.jaecoo.media.data.OtaPostUpdateHelper.launchHomeScreen(ownerContext)
            if (res.restartedPackages.isNotEmpty()) {
                "รีสตาร์ท Launcher (${res.restartedPackages.joinToString()}) และเปิดหน้า Home แล้ว"
            } else {
                val pkgs = res.resolvedPackages.joinToString().ifBlank { "ไม่พบชื่อ Launcher" }
                "ส่งคำสั่งรีเฟรชหน้า Home ผ่าน Dhizuku แล้ว ($pkgs ถูกล็อกไม่ให้ปิดโดยเฟิร์มแวร์รถ)"
            }
        } catch (t: Throwable) {
            "ERR:${t.message ?: t.javaClass.simpleName}"
        }
    }
}
