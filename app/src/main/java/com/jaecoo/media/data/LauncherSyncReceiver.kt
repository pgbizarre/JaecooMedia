package com.jaecoo.media.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Inert manifest component disabled by default.
 * Toggling this component DISABLED -> ENABLED -> DISABLED with DONT_KILL_APP
 * forces PackageManagerService to dispatch ACTION_PACKAGE_CHANGED and
 * LauncherApps.Callback.onPackageChanged so OEM car Home Launchers reload the app icon.
 */
class LauncherSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) = Unit
}
