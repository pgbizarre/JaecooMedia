package com.jaecoo.media.data

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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

    private val lock = Any()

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

        // Toggle inert receiver state so PackageManagerService always broadcasts ACTION_PACKAGE_CHANGED
        val syncComponent = ComponentName(appCtx, LauncherSyncReceiver::class.java)
        runCatching {
            pm.setComponentEnabledSetting(
                syncComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            Thread.sleep(150)
            pm.setComponentEnabledSetting(
                syncComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    fun killBackgroundLaunchers(context: Context) {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(homeIntent, 0)
            }
        }.getOrDefault(emptyList())

        resolveInfos
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != appCtx.packageName }
            .forEach { homePkg ->
                runCatching { am.killBackgroundProcesses(homePkg) }
            }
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
