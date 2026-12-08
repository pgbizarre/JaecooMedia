package com.jaecoo.media.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jaecoo.media.JaecooMediaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val app = context.applicationContext as? JaecooMediaApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.wifiControlManager.tryAutoEnableWifiOnStart(fromBootReceiver = true)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
