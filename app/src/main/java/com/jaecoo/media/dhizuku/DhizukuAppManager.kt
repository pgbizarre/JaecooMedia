package com.jaecoo.media.dhizuku

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.jaecoo.media.data.InstallResultReceiver
import com.jaecoo.media.data.OtaPostUpdateHelper
import com.jaecoo.media.data.ServicePackageOpBus
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import com.rosan.dhizuku.api.DhizukuUserServiceArgs
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

enum class DhizukuStatus {
    NOT_INSTALLED,
    NOT_DEVICE_OWNER,
    NEED_PERMISSION,
    READY
}

enum class AppRunState {
    ACTIVE_NOW,
    BACKGROUND_IDLE,
    STOPPED,
    HIDDEN
}

data class ManagedAppItem(
    val packageName: String,
    val label: String,
    val isEnabled: Boolean,
    val isSystemApp: Boolean,
    val hasLauncherIcon: Boolean,
    val isProtected: Boolean,
    val icon: Drawable?,
    val runState: AppRunState = AppRunState.BACKGROUND_IDLE,
    val lastActiveMinutes: Int? = null
)

class DhizukuAppManager(private val context: Context) {

    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val recentForceStoppedAt = ConcurrentHashMap<String, Long>()

    private val _status = MutableStateFlow(DhizukuStatus.NOT_INSTALLED)
    val status: StateFlow<DhizukuStatus> = _status.asStateFlow()

    private val _isDirectOwner = MutableStateFlow(false)
    val isDirectOwner: StateFlow<Boolean> = _isDirectOwner.asStateFlow()

    private val _hasUsageAccess = MutableStateFlow(false)
    val hasUsageAccess: StateFlow<Boolean> = _hasUsageAccess.asStateFlow()

    private val bindMutex = Mutex()

    @Volatile
    private var deviceService: IDhizukuDeviceService? = null
    private var pendingBind: CompletableDeferred<IDhizukuDeviceService>? = null

    private val userServiceArgs = DhizukuUserServiceArgs(
        ComponentName(context, DhizukuDeviceService::class.java)
    )

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = IDhizukuDeviceService.Stub.asInterface(service)
            deviceService = stub
            pendingBind?.complete(stub)
            pendingBind = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            deviceService = null
        }
    }

    init {
        refreshStatus()
    }

    fun isDirectDeviceOwner(): Boolean {
        return runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)
    }

    fun isUsageStatsPermissionGranted(): Boolean {
        val granted = runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        _hasUsageAccess.value = granted
        return granted
    }

    fun openUsageAccessSettings(): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun refreshStatus(): DhizukuStatus {
        val direct = isDirectDeviceOwner()
        _isDirectOwner.value = direct
        isUsageStatsPermissionGranted()
        val current = if (direct) DhizukuStatus.READY else computeDhizukuBridgeStatus()
        _status.value = current
        return current
    }

    private fun computeDhizukuBridgeStatus(): DhizukuStatus {
        if (!isDhizukuInstalled()) return DhizukuStatus.NOT_INSTALLED
        val initialized = runCatching { Dhizuku.init(context) }.getOrDefault(false)
        if (!initialized) return DhizukuStatus.NOT_DEVICE_OWNER
        val granted = runCatching { Dhizuku.isPermissionGranted() }.getOrDefault(false)
        return if (granted) DhizukuStatus.READY else DhizukuStatus.NEED_PERMISSION
    }

    fun isDhizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(DHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun requestPermission() {
        if (isDirectDeviceOwner()) {
            refreshStatus()
            return
        }
        runCatching {
            if (!Dhizuku.init(context)) {
                refreshStatus()
                return
            }
            Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
                override fun onRequestPermission(grantResult: Int) {
                    refreshStatus()
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        _status.value = DhizukuStatus.READY
                    }
                }
            })
        }.onFailure {
            refreshStatus()
        }
    }

    fun openDhizukuApp(): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(DHIZUKU_PACKAGE) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return true
    }

    suspend fun loadInstalledApps(): List<ManagedAppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launcherPackages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, flags)
            }
        }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()

        val apps = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(flags)
            }
        }.getOrDefault(emptyList())

        val now = System.currentTimeMillis()
        val runningProcPackages = runCatching {
            activityManager.runningAppProcesses.orEmpty()
                .filter { it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE }
                .flatMap { it.pkgList?.toList().orEmpty() }
                .toSet()
        }.getOrDefault(emptySet())

        @Suppress("DEPRECATION")
        val runningServicePackages = runCatching {
            activityManager.getRunningServices(150).orEmpty()
                .mapNotNull { it.service?.packageName }
                .toSet()
        }.getOrDefault(emptySet())

        val usageActiveForeground = mutableSetOf<String>()
        val usageLastUsedMs = mutableMapOf<String, Long>()
        if (isUsageStatsPermissionGranted()) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usm != null) {
                runCatching {
                    val events = usm.queryEvents(now - 2 * 60 * 60_000L, now)
                    val ev = UsageEvents.Event()
                    val latestType = mutableMapOf<String, Int>()
                    while (events.hasNextEvent()) {
                        events.getNextEvent(ev)
                        val pkg = ev.packageName ?: continue
                        usageLastUsedMs[pkg] = maxOf(usageLastUsedMs[pkg] ?: 0L, ev.timeStamp)
                        if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                            ev.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                            ev.eventType == UsageEvents.Event.ACTIVITY_STOPPED
                        ) {
                            latestType[pkg] = ev.eventType
                        }
                    }
                    latestType.forEach { (pkg, type) ->
                        if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                            usageActiveForeground.add(pkg)
                        }
                    }
                }
                runCatching {
                    val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24 * 60 * 60_000L, now)
                    stats.orEmpty().forEach { s ->
                        val pkg = s.packageName ?: return@forEach
                        if (s.lastTimeUsed > 0L) {
                            usageLastUsedMs[pkg] = maxOf(usageLastUsedMs[pkg] ?: 0L, s.lastTimeUsed)
                        }
                    }
                }
            }
        }

        val candidatePackages = apps.mapNotNull { it.packageName }.toTypedArray()
        val dpmHiddenSet = when {
            isDirectDeviceOwner() -> {
                val admin = JaecooDeviceAdminReceiver.getComponentName(context)
                candidatePackages.filter { pkg ->
                    runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)
                }.toSet()
            }
            refreshStatus() == DhizukuStatus.READY && candidatePackages.isNotEmpty() -> {
                runCatching {
                    getOrBindService().getHiddenPackages(candidatePackages).toSet()
                }.getOrDefault(emptySet())
            }
            else -> emptySet()
        }

        apps.mapNotNull { info ->
            val pkg = info.packageName ?: return@mapNotNull null
            val hasLauncher = launcherPackages.contains(pkg)
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isHiddenByDpm = dpmHiddenSet.contains(pkg)
            val isVisible = info.enabled && !isHiddenByDpm
            if (!hasLauncher && isVisible && isSystem) return@mapNotNull null

            val isFlagStopped = (info.flags and ApplicationInfo.FLAG_STOPPED) != 0
            val lastUsed = usageLastUsedMs[pkg] ?: 0L
            val manualStoppedAt = recentForceStoppedAt[pkg] ?: 0L
            if (lastUsed > manualStoppedAt && manualStoppedAt > 0L) {
                recentForceStoppedAt.remove(pkg)
            }
            val isManuallyStopped = manualStoppedAt > 0L && lastUsed <= manualStoppedAt
            val lastMinutes = if (lastUsed > 0L) ((now - lastUsed) / 60_000L).toInt().coerceAtLeast(0) else null

            val runState = when {
                !isVisible -> AppRunState.HIDDEN
                pkg == context.packageName ||
                    runningProcPackages.contains(pkg) ||
                    runningServicePackages.contains(pkg) ||
                    usageActiveForeground.contains(pkg) ||
                    (!isFlagStopped && !isManuallyStopped && lastMinutes != null && lastMinutes <= 10) -> AppRunState.ACTIVE_NOW
                isFlagStopped || isManuallyStopped -> AppRunState.STOPPED
                else -> AppRunState.BACKGROUND_IDLE
            }

            val label = runCatching { pm.getApplicationLabel(info).toString() }
                .getOrDefault(pkg)
                .ifBlank { pkg }
            val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
            val isProtected = PROTECTED_PACKAGES.contains(pkg) || pkg == context.packageName

            ManagedAppItem(
                packageName = pkg,
                label = label,
                isEnabled = isVisible,
                isSystemApp = isSystem,
                hasLauncherIcon = hasLauncher,
                isProtected = isProtected,
                icon = icon,
                runState = runState,
                lastActiveMinutes = lastMinutes
            )
        }.sortedWith(
            compareBy<ManagedAppItem> { it.isEnabled }
                .thenBy { it.runState != AppRunState.ACTIVE_NOW }
                .thenBy { it.isSystemApp }
                .thenBy { it.label.lowercase() }
        )
    }

    suspend fun setPackageVisible(packageName: String, visible: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (PROTECTED_PACKAGES.contains(packageName) || packageName == context.packageName) {
                    error("ไม่สามารถซ่อนแอประบบสำคัญนี้ได้")
                }
                if (isDirectDeviceOwner()) {
                    val admin = JaecooDeviceAdminReceiver.getComponentName(context)
                    val ok = dpm.setApplicationHidden(admin, packageName, !visible)
                    if (visible) {
                        runCatching { dpm.enableSystemApp(admin, packageName) }
                    }
                    if (!ok) error("ระบบไม่อนุญาตให้เปลี่ยนสถานะ $packageName")
                    return@runCatching "OK"
                }

                if (refreshStatus() != DhizukuStatus.READY) {
                    error("Dhizuku ยังไม่พร้อมใช้งาน (กรุณาเปิดแอปและอนุญาตสิทธิ์ให้ JaecooMedia ก่อน)")
                }
                val service = getOrBindService()
                val res = service.setPackageHidden(packageName, !visible)
                if (res.startsWith("ERR")) {
                    error(res.removePrefix("ERR").trim(':', ' '))
                }
                res
            }
        }

    suspend fun stopPackage(packageName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (PROTECTED_PACKAGES.contains(packageName) || packageName == context.packageName) {
                error("ไม่สามารถหยุดแอประบบสำคัญนี้ได้")
            }
            if (isDirectDeviceOwner()) {
                val admin = JaecooDeviceAdminReceiver.getComponentName(context)
                val failed = dpm.setPackagesSuspended(admin, arrayOf(packageName), true)
                if (failed.contains(packageName)) {
                    error("ระบบไม่อนุญาตให้หยุดแอป $packageName")
                }
                Thread.sleep(250)
                dpm.setPackagesSuspended(admin, arrayOf(packageName), false)
                recentForceStoppedAt[packageName] = System.currentTimeMillis()
                return@runCatching "OK"
            }

            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            val service = getOrBindService()
            val res = service.stopPackage(packageName)
            if (res.startsWith("ERR")) {
                error(res.removePrefix("ERR").trim(':', ' '))
            }
            recentForceStoppedAt[packageName] = System.currentTimeMillis()
            res
        }
    }

    suspend fun installApk(
        apkFile: File,
        refreshLauncherAfterUpdate: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isDirectDeviceOwner()) {
                OtaPostUpdateHelper.markPendingOta(context, refreshLauncherAfterUpdate)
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
                        session.openWrite("jaecoo_do_update", 0, apkFile.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                    val intent = Intent(context, InstallResultReceiver::class.java).apply {
                        action = "com.jaecoo.media.INSTALL_COMMIT"
                    }
                    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }
                    val pendingIntent = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                    session.commit(pendingIntent.intentSender)
                }
                return@runCatching "OK"
            }

            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            OtaPostUpdateHelper.markPendingOta(context, refreshLauncherAfterUpdate)
            val service = getOrBindService()
            ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val res = service.installApkFromFd(pfd, apkFile.length(), context.packageName)
                if (res.startsWith("ERR")) {
                    OtaPostUpdateHelper.clearPendingOta(context)
                    error(res.removePrefix("ERR").trim(':', ' '))
                }
                res
            }
        }
    }

    @Suppress("DEPRECATION")
    suspend fun setWifiEnabled(enable: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isDirectDeviceOwner()) {
                if (runCatching { wifiManager.isWifiEnabled }.getOrNull() == enable) {
                    return@runCatching "OK"
                }

                val admin = JaecooDeviceAdminReceiver.getComponentName(context)
                runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_WIFI) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CHANGE_WIFI_STATE) }
                }
                if (enable) {
                    runCatching {
                        dpm.setGlobalSetting(admin, Settings.Global.WIFI_SLEEP_POLICY, "2")
                    }
                }

                if (enable) {
                    val apWasActive = runCatching {
                        val method = wifiManager.javaClass.getMethod("isWifiApEnabled")
                        method.invoke(wifiManager) as? Boolean
                    }.getOrDefault(false) ?: false

                    if (apWasActive) {
                        // Attempt to disable SoftAP / Hotspot before enabling station Wi-Fi
                        runCatching { wifiManager.javaClass.getMethod("stopSoftAp").invoke(wifiManager) }
                        runCatching {
                            wifiManager.javaClass.getMethod(
                                "setWifiApEnabled",
                                WifiConfiguration::class.java,
                                Boolean::class.javaPrimitiveType
                            ).invoke(wifiManager, null, false)
                        }
                        runCatching {
                            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                            cm.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType).invoke(cm, 0)
                        }
                        delay(650L)
                    }
                }

                var ok = runCatching { wifiManager.setWifiEnabled(enable) }.getOrDefault(false)
                if (!ok) {
                    runCatching {
                        dpm.setGlobalSetting(admin, Settings.Global.WIFI_ON, if (enable) "1" else "0")
                    }
                    delay(350L)
                    ok = runCatching { wifiManager.isWifiEnabled }.getOrNull() == enable
                } else {
                    delay(200L)
                    if (runCatching { wifiManager.isWifiEnabled }.getOrNull() != enable &&
                        wifiManager.wifiState != WifiManager.WIFI_STATE_ENABLING &&
                        wifiManager.wifiState != WifiManager.WIFI_STATE_DISABLING
                    ) {
                        ok = false
                    }
                }

                if (!ok) {
                    val airplane = runCatching {
                        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                    }.getOrDefault(false)
                    val apEnabled = runCatching {
                        val method = wifiManager.javaClass.getMethod("isWifiApEnabled")
                        method.invoke(wifiManager) as? Boolean
                    }.getOrDefault(false) ?: false

                    when {
                        airplane -> error("โหมดเครื่องบินเปิดอยู่ ทำให้เปิด Wi-Fi ไม่ได้")
                        apEnabled -> error("รถกำลังเปิด Hotspot / Wireless CarPlay (SoftAP) อยู่ — ระบบรถบล็อกไม่ให้แอปภายนอกปิด CarPlay เอง ให้กดเปิด Wi-Fi ที่หน้าตั้งค่ารถด้านล่างเพื่อสลับจาก CarPlay เป็น Wi-Fi ครับ")
                        else -> error("เฟิร์มแวร์รถบล็อกการสั่งเปิด/ปิด Wi-Fi โดยตรง (state=${wifiManager.wifiState}, DO=true) — ต้องกดสลับผ่านหน้าตั้งค่า Wi-Fi ของตัวรถ")
                    }
                }
                return@runCatching "OK"
            }

            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            val res = getOrBindService().setWifiEnabled(enable)
            if (res.startsWith("ERR")) {
                val detail = res.removePrefix("ERR").trim(':', ' ')
                if (detail.contains("CHANGE_WIFI_STATE", ignoreCase = true)) {
                    error("ตัวแอป Dhizuku ไม่มีสิทธิ์ CHANGE_WIFI_STATE — แนะนำโอนสิทธิ์ Device Owner ให้ JaecooMedia โดยตรง (ดูวิธีในแท็บ Wi-Fi)")
                } else {
                    error(detail)
                }
            }
            res
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun connectWifi(ssid: String, security: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (isDirectDeviceOwner()) {
                    if (!wifiManager.isWifiEnabled) {
                        wifiManager.setWifiEnabled(true)
                    }
                    val legacyAdded = runCatching {
                        val cfg = WifiConfiguration().apply {
                            SSID = "\"$ssid\""
                            when (security.lowercase()) {
                                "open" -> allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                                else -> preSharedKey = "\"$password\""
                            }
                        }
                        val netId = wifiManager.addNetwork(cfg)
                        if (netId != -1) {
                            wifiManager.disconnect()
                            wifiManager.enableNetwork(netId, true)
                            wifiManager.reconnect()
                        } else false
                    }.getOrDefault(false)

                    var suggestionCode = WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_INTERNAL
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
                        when (security.lowercase()) {
                            "open" -> Unit
                            "wpa3" -> builder.setWpa3Passphrase(password)
                            else -> builder.setWpa2Passphrase(password)
                        }
                        val list = listOf(builder.build())
                        runCatching { wifiManager.removeNetworkSuggestions(list) }
                        suggestionCode = wifiManager.addNetworkSuggestions(list)
                    }
                    if (!legacyAdded && suggestionCode != WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                        error("ส่งคำสั่งเชื่อมต่อไม่สำเร็จ (code=$suggestionCode)")
                    }
                    return@runCatching "OK"
                }

                if (refreshStatus() != DhizukuStatus.READY) {
                    error("Dhizuku ยังไม่พร้อมใช้งาน")
                }
                val res = getOrBindService().connectWifi(ssid, security, password)
                if (res.startsWith("ERR")) {
                    error(res.removePrefix("ERR").trim(':', ' '))
                }
                res
            }
        }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun getWifiStatusViaDhizuku(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isDirectDeviceOwner()) {
                val enabled = wifiManager.isWifiEnabled
                val ssid = wifiManager.connectionInfo?.ssid?.trim('"')?.takeIf {
                    it.isNotBlank() && it != "<unknown ssid>"
                }.orEmpty()
                val rssi = wifiManager.connectionInfo?.rssi ?: -127
                return@runCatching "$enabled|$ssid|$rssi"
            }
            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            getOrBindService().getWifiStatus()
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun getScanResultsViaDhizuku(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (isDirectDeviceOwner()) {
                runCatching { wifiManager.startScan() }
                val results = wifiManager.scanResults.orEmpty()
                return@runCatching results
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
            }
            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            getOrBindService().getScanResults()
        }
    }

    suspend fun refreshHomeLauncher(): Result<String> = withContext(Dispatchers.IO + NonCancellable) {
        runCatching {
            if (isDirectDeviceOwner()) {
                OtaPostUpdateHelper.ensureSelfVisibleAndPulseLauncher(context)
                val res = OtaPostUpdateHelper.killBackgroundLaunchers(context)
                delay(if (res.restartedPackages.isNotEmpty()) 350L else 150L)
                val launched = withContext(Dispatchers.Main) {
                    OtaPostUpdateHelper.launchHomeScreenNow(context)
                }
                return@runCatching if (res.restartedPackages.isNotEmpty()) {
                    "รีสตาร์ท Launcher (${res.restartedPackages.joinToString()} • ${res.restartMethod}) และเปิดหน้า Home แล้ว"
                } else {
                    val pkgInfo = res.resolvedPackages.joinToString().ifBlank { "Home Launcher" }
                    val homeNote = if (launched) "สลับไปหน้า Home แล้ว" else "เปิดหน้า Home อัตโนมัติไม่สำเร็จ"
                    "ส่งสัญญาณรีเฟรชไอคอน (Alias Pulse) และ$homeNote • เฟิร์มแวร์รถล็อกไม่ให้ปิด $pkgInfo อัตโนมัติ (แนะนำกด 'รีสตาร์ทจอรถ' 1 รอบหากยังไม่ขึ้น)"
                }
            }
            if (refreshStatus() != DhizukuStatus.READY) {
                error("Dhizuku ยังไม่พร้อมใช้งาน")
            }
            OtaPostUpdateHelper.ensureSelfVisibleAndPulseLauncher(context)
            val res = getOrBindService().refreshHomeState(context.packageName)
            delay(250L)
            withContext(Dispatchers.Main) {
                OtaPostUpdateHelper.launchHomeScreenNow(context)
            }
            if (res.startsWith("ERR")) {
                error(res.removePrefix("ERR").trim(':', ' '))
            }
            res.ifBlank { "รีเฟรชหน้า Home ผ่าน Dhizuku แล้ว" }
        }
    }

    fun rebootDeviceAsOwner(): Result<String> {
        return runCatching {
            if (!isDirectDeviceOwner()) {
                error("คำสั่งรีสตาร์ทเครื่องต้องโอนสิทธิ์ Device Owner ให้ JaecooMedia โดยตรงก่อน")
            }
            dpm.reboot(JaecooDeviceAdminReceiver.getComponentName(context))
            "กำลังรีสตาร์ทจอรถ..."
        }
    }

    suspend fun installPackageApks(apkFiles: List<File>): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val validFiles = apkFiles.filter { it.exists() && it.length() > 0L }
            if (validFiles.isEmpty()) error("ไม่พบไฟล์ APK สำหรับติดตั้ง")
            val packageInstaller = context.packageManager.packageInstaller
            val requestId = UUID.randomUUID().toString()
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = packageInstaller.createSession(params)
            packageInstaller.openSession(sessionId).use { session ->
                validFiles.forEachIndexed { idx, apk ->
                    apk.inputStream().use { input ->
                        session.openWrite("split_$idx.apk", 0, apk.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }
                val intent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.ACTION_SERVICE_PACKAGE_OP
                    putExtra(InstallResultReceiver.EXTRA_REQUEST_ID, requestId)
                    putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, validFiles.first().parentFile?.name.orEmpty())
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, requestId.hashCode(), intent, flags)
                session.commit(pendingIntent.intentSender)
            }

            val result = withTimeoutOrNull(90_000L) {
                ServicePackageOpBus.results.first { it.requestId == requestId }
            } ?: error("หมดเวลารอผลการติดตั้งแอป")

            if (!result.success) {
                error(result.message ?: "ติดตั้งไม่สำเร็จ")
            }
            "OK"
        }
    }

    suspend fun clearDirectDeviceOwner(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isDirectDeviceOwner()) {
                return@runCatching "JaecooMedia ไม่ได้ถือสิทธิ์ Device Owner อยู่แล้ว"
            }
            @Suppress("DEPRECATION")
            dpm.clearDeviceOwnerApp(context.packageName)
            delay(500L)
            refreshStatus()
            if (isDirectDeviceOwner()) {
                error("ระบบรถไม่อนุญาตให้ clearDeviceOwnerApp ล้างสิทธิ์อัตโนมัติ")
            }
            "ยกเลิกสิทธิ์ Device Owner ของ JaecooMedia เรียบร้อยแล้ว"
        }
    }

    fun promptUninstallPackage(packageName: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    suspend fun uninstallPackage(packageName: String, allowDhizuku: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val isProtectedPkg = PROTECTED_PACKAGES.contains(packageName) &&
                !(allowDhizuku && packageName == DHIZUKU_PACKAGE)
            if (isProtectedPkg || packageName == context.packageName) {
                error("ไม่สามารถลบแอประบบสำคัญได้: $packageName")
            }
            val packageInstaller = context.packageManager.packageInstaller
            val requestId = UUID.randomUUID().toString()
            val intent = Intent(context, InstallResultReceiver::class.java).apply {
                action = InstallResultReceiver.ACTION_SERVICE_PACKAGE_OP
                putExtra(InstallResultReceiver.EXTRA_REQUEST_ID, requestId)
                putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, packageName)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, requestId.hashCode(), intent, flags)
            packageInstaller.uninstall(packageName, pendingIntent.intentSender)

            val result = withTimeoutOrNull(45_000L) {
                ServicePackageOpBus.results.first { it.requestId == requestId }
            } ?: error("หมดเวลารอผลการลบ $packageName")

            if (!result.success) {
                error(result.message ?: "ลบ $packageName ไม่สำเร็จ")
            }
            "OK"
        }
    }

    private suspend fun getOrBindService(): IDhizukuDeviceService = bindMutex.withLock {
        deviceService?.let { existing ->
            val alive = runCatching {
                existing.asBinder().pingBinder() && existing.ping()
            }.getOrDefault(false)
            if (alive) return@withLock existing
            deviceService = null
        }

        val deferred = CompletableDeferred<IDhizukuDeviceService>()
        pendingBind = deferred
        withContext(Dispatchers.Main) {
            val started = Dhizuku.bindUserService(userServiceArgs, serviceConnection)
            if (!started) {
                pendingBind?.completeExceptionally(IllegalStateException("ไม่สามารถผูกบริการ Dhizuku ได้"))
                pendingBind = null
            }
        }
        withTimeout(6_500L) {
            deferred.await()
        }
    }

    companion object {
        const val DHIZUKU_PACKAGE = "com.rosan.dhizuku"

        private val PROTECTED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.android.providers.settings",
            "com.android.shell",
            DHIZUKU_PACKAGE
        )
    }
}
