package com.jaecoo.media.dhizuku

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import com.jaecoo.media.JaecooMediaApp

class JaecooDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        (context.applicationContext as? JaecooMediaApp)?.dhizukuAppManager?.refreshStatus()
    }

    override fun onTransferOwnershipComplete(context: Context, bundle: PersistableBundle?) {
        super.onTransferOwnershipComplete(context, bundle)
        (context.applicationContext as? JaecooMediaApp)?.dhizukuAppManager?.refreshStatus()
    }

    companion object {
        fun getComponentName(context: Context): ComponentName {
            return ComponentName(context, JaecooDeviceAdminReceiver::class.java)
        }
    }
}
