package com.jaecoo.media.data

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.jaecoo.media.MainActivity
import com.jaecoo.media.dhizuku.JaecooDeviceAdminReceiver

object OtaPostUpdateHelper {
    private const val PREFS_NAME = "updater_prefs"
    private const val KEY_PENDING_OTA_TS = "pending_ota_ts"
    private const val KEY_PENDING_OTA_REFRESH = "pending_ota_refresh_launcher"
    private const val KEY_OPEN_OTA_TAB_UNTIL = "open_ota_tab_until"
    private const val OTA_WINDOW_MS = 10 * 60 * 1000L
    private const val POST_OTA_TAB_WINDOW_MS = 2 * 60 * 1000L
    const val EXTRA_OPEN_OTA_TAB = "com.jaecoo.media.EXTRA_OPEN_OTA_TAB"
    private const val REFRESH_ALIAS_SUFFIX = ".LauncherRefreshAlias"

    private val NON_HOME_SKIP_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.provision",
        "com.android.car.provision",
        "com.android.sdksetup",
        "com.google.android.setupwizard"
    )

    private val lock = Any()

    fun resetRefreshAliasIfNeeded(context: Context) {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val alias = ComponentName(appCtx.packageName, "${appCtx.packageName}$REFRESH_ALIAS_SUFFIX")
        runCatching {
            val state = pm.getComponentEnabledSetting(alias)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(
                    alias,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    fun consumeShouldOpenOtaTab(context: Context, intent: Intent?): Boolean {
        val fromExtra = intent?.getBooleanExtra(EXTRA_OPEN_OTA_TAB, false) == true
        if (fromExtra) {
            intent?.removeExtra(EXTRA_OPEN_OTA_TAB)
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val until = prefs.getLong(KEY_OPEN_OTA_TAB_UNTIL, 0L)
        if (until > 0L) {
            prefs.edit().remove(KEY_OPEN_OTA_TAB_UNTIL).apply()
        }
        return fromExtra || (until > 0L && System.currentTimeMillis() <= until)
    }

    fun markPendingOta(context: Context, refreshLauncher: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_PENDING_OTA_TS, System.currentTimeMillis())
            .putBoolean(KEY_PENDING_OTA_REFRESH, refreshLauncher)
            .commit()
    }

    fun clearPendingOta(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_OTA_TS)
            .remove(KEY_PENDING_OTA_REFRESH)
            .apply()
    }

    fun ensureSelfVisibleAndPulseLauncher(context: Context) {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager

        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(appCtx, MainActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }

        val dpm = appCtx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = JaecooDeviceAdminReceiver.getComponentName(appCtx)
        if (dpm != null && runCatching { dpm.isDeviceOwnerApp(appCtx.packageName) }.getOrDefault(false)) {
            runCatching { dpm.setApplicationHidden(admin, appCtx.packageName, false) }
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(appCtx.packageName), false) }
        }

        // Toggle a real CATEGORY_LAUNCHER activity-alias (DISABLED -> ENABLED -> DISABLED) so
        // LauncherAppsService fires onPackageChanged with an actual launcher activity change.
        val aliasComponent = ComponentName(appCtx.packageName, "${appCtx.packageName}$REFRESH_ALIAS_SUFFIX")
        runCatching {
            try {
                pm.setComponentEnabledSetting(
                    aliasComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                Thread.sleep(350L)
            } finally {
                runCatching {
                    pm.setComponentEnabledSetting(
                        aliasComponent,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }

        // Also pulse inert BroadcastReceiver for OEM launchers listening to any PACKAGE_CHANGED
        val syncComponent = ComponentName(appCtx, LauncherSyncReceiver::class.java)
        runCatching {
            try {
                pm.setComponentEnabledSetting(
                    syncComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
                Thread.sleep(120L)
            } finally {
                runCatching {
                    pm.setComponentEnabledSetting(
                        syncComponent,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }

    data class LauncherRestartResult(
        val resolvedPackages: List<String>,
        val restartedPackages: List<String>,
        val restartMethod: String = ""
    )

    private fun queryCategoryActivities(pm: PackageManager, category: String): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveDefaultHomeComponent(
        pm: PackageManager,
        selfPackage: String,
        extraSkip: String = ""
    ): ComponentName? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull() ?: return null
        val ai = resolved.activityInfo ?: return null
        if (ai.packageName == selfPackage ||
            ai.packageName == extraSkip ||
            NON_HOME_SKIP_PACKAGES.contains(ai.packageName)
        ) {
            return null
        }
        return ComponentName(ai.packageName, ai.name)
    }

    fun resolveHomeLauncherPackages(context: Context, extraSkip: String = ""): List<String> {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val defaultPkg = resolveDefaultHomeComponent(pm, appCtx.packageName, extraSkip)?.packageName
        val primaryHomes = queryCategoryActivities(pm, Intent.CATEGORY_HOME).mapNotNull { it.activityInfo?.packageName }
        val secondaryHomes = queryCategoryActivities(pm, "android.intent.category.SECONDARY_HOME").mapNotNull { it.activityInfo?.packageName }

        return (listOfNotNull(defaultPkg) + primaryHomes + secondaryHomes)
            .distinct()
            .filter { pkg ->
                pkg.isNotBlank() &&
                    pkg != appCtx.packageName &&
                    (extraSkip.isBlank() || pkg != extraSkip) &&
                    !NON_HOME_SKIP_PACKAGES.contains(pkg)
            }
    }

    fun restartHomeLaunchersWithDpm(
        context: Context,
        dpm: DevicePolicyManager?,
        admin: ComponentName?,
        extraSkip: String = ""
    ): LauncherRestartResult {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val homePkgs = resolveHomeLauncherPackages(appCtx, extraSkip = extraSkip)
        val restarted = mutableListOf<String>()
        var methodUsed = ""
        val defaultHomeBefore = resolveDefaultHomeComponent(pm, appCtx.packageName, extraSkip)

        homePkgs.forEach { homePkg ->
            var stoppedViaDo = false

            if (dpm != null && admin != null) {
                // Method A: setApplicationHidden(true -> false) kills the active Home process at PMS level
                // where setPackagesSuspended is blocked by AOSP for the default launcher. Data is preserved.
                var hid = false
                runCatching {
                    try {
                        hid = dpm.setApplicationHidden(admin, homePkg, true)
                        if (hid) {
                            Thread.sleep(450L)
                        }
                    } finally {
                        if (hid) {
                            runCatching { dpm.setApplicationHidden(admin, homePkg, false) }
                            runCatching { dpm.enableSystemApp(admin, homePkg) }
                        }
                    }
                }
                if (hid) {
                    stoppedViaDo = true
                    restarted.add(homePkg)
                    methodUsed = "setApplicationHidden"
                    runCatching { Thread.sleep(150L) }
                    if (defaultHomeBefore != null &&
                        defaultHomeBefore.packageName == homePkg &&
                        resolveDefaultHomeComponent(pm, appCtx.packageName, extraSkip) == null
                    ) {
                        val homeFilter = IntentFilter(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            addCategory(Intent.CATEGORY_DEFAULT)
                        }
                        runCatching { dpm.addPersistentPreferredActivity(admin, homeFilter, defaultHomeBefore) }
                    }
                }

                // Method B: Fallback to setPackagesSuspended if OEM blocked setApplicationHidden
                if (!stoppedViaDo) {
                    runCatching {
                        val failed = try {
                            val res = dpm.setPackagesSuspended(admin, arrayOf(homePkg), true)
                            if (!res.contains(homePkg)) {
                                Thread.sleep(400L)
                            }
                            res
                        } finally {
                            runCatching { dpm.setPackagesSuspended(admin, arrayOf(homePkg), false) }
                        }
                        if (!failed.contains(homePkg)) {
                            stoppedViaDo = true
                            restarted.add(homePkg)
                            if (methodUsed.isBlank()) methodUsed = "setPackagesSuspended"
                        }
                    }
                }
            }

            if (!stoppedViaDo) {
                runCatching { am?.killBackgroundProcesses(homePkg) }
                @Suppress("DEPRECATION")
                runCatching { am?.restartPackage(homePkg) }
            }
        }

        return LauncherRestartResult(
            resolvedPackages = homePkgs,
            restartedPackages = restarted.distinct(),
            restartMethod = methodUsed
        )
    }

    fun killBackgroundLaunchers(context: Context): LauncherRestartResult {
        val appCtx = context.applicationContext
        val dpm = appCtx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val isDo = dpm != null && runCatching { dpm.isDeviceOwnerApp(appCtx.packageName) }.getOrDefault(false)
        val admin = if (isDo) JaecooDeviceAdminReceiver.getComponentName(appCtx) else null
        return restartHomeLaunchersWithDpm(appCtx, if (isDo) dpm else null, admin)
    }

    fun launchHomeScreenNow(context: Context, extraSkip: String = ""): Boolean {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val targetComponent = resolveDefaultHomeComponent(pm, appCtx.packageName, extraSkip)
            ?: resolveHomeLauncherPackages(appCtx, extraSkip).firstOrNull()?.let { pkg ->
                val list = runCatching {
                    val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.queryIntentActivities(q, PackageManager.ResolveInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.queryIntentActivities(q, 0)
                    }
                }.getOrDefault(emptyList())
                list.firstOrNull()?.activityInfo?.let { ComponentName(it.packageName, it.name) }
            }

        val specificHomeIntent = if (targetComponent != null) {
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                component = targetComponent
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
            }
        } else null

        val genericHomeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            )
        }

        if (specificHomeIntent != null && runCatching { appCtx.startActivity(specificHomeIntent) }.isSuccess) {
            return true
        }
        return runCatching { appCtx.startActivity(genericHomeIntent) }.isSuccess
    }

    fun launchHomeScreen(context: Context): Boolean {
        val appCtx = context.applicationContext
        return runCatching {
            Handler(Looper.getMainLooper()).post {
                launchHomeScreenNow(appCtx)
            }
            true
        }.getOrDefault(false)
    }

    fun handlePostUpdate(context: Context, allowRelaunch: Boolean) {
        val appCtx = context.applicationContext
        ensureSelfVisibleAndPulseLauncher(appCtx)
        killBackgroundLaunchers(appCtx)

        if (!allowRelaunch) return

        val shouldRefresh: Boolean
        val shouldRelaunch: Boolean
        synchronized(lock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val ts = prefs.getLong(KEY_PENDING_OTA_TS, 0L)
            shouldRefresh = prefs.getBoolean(KEY_PENDING_OTA_REFRESH, true)
            val isFreshOta = ts > 0L && (System.currentTimeMillis() - ts) in 0L..OTA_WINDOW_MS
            shouldRelaunch = isFreshOta
            if (isFreshOta) {
                prefs.edit()
                    .remove(KEY_PENDING_OTA_TS)
                    .remove(KEY_PENDING_OTA_REFRESH)
                    .putLong(KEY_OPEN_OTA_TAB_UNTIL, System.currentTimeMillis() + POST_OTA_TAB_WINDOW_MS)
                    .commit()
            }
        }

        if (!shouldRelaunch) return

        // Brief pause after package replacement / launcher cache sync before bringing JaecooMedia back to the Update tab.
        runCatching { Thread.sleep(if (shouldRefresh) 450L else 300L) }

        runCatching {
            val launch = Intent(appCtx, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                putExtra(EXTRA_OPEN_OTA_TAB, true)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            appCtx.startActivity(launch)
        }
    }
}
