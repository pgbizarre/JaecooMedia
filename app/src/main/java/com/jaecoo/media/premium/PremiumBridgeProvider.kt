package com.jaecoo.media.premium

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import com.jaecoo.media.JaecooMediaApp

/**
 * Signature-protected ContentProvider exposing the car's canonical Device ID and
 * active Premium session token strictly to companion apps signed with the same release key
 * (such as JaecooGMaps).
 */
class PremiumBridgeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!isCallerTrusted()) return null
        val app = context?.applicationContext as? JaecooMediaApp ?: return null
        if (method != METHOD_GET_BRIDGE) return null

        val data = app.premiumManager.getBridgeData()
        return Bundle().apply {
            data.forEach { (k, v) -> putString(k, v) }
        }
    }

    @Suppress("DEPRECATION")
    private fun isCallerTrusted(): Boolean {
        val ctx = context ?: return false
        val callingUid = Binder.getCallingUid()
        if (callingUid == Process.myUid()) return true
        val pm = ctx.packageManager
        val packages = pm.getPackagesForUid(callingUid) ?: return false
        return packages.any { pkg ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.checkSignatures(ctx.packageName, pkg) == PackageManager.SIGNATURE_MATCH
            } else {
                pm.checkSignatures(ctx.packageName, pkg) == PackageManager.SIGNATURE_MATCH
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val METHOD_GET_BRIDGE = "get_license_bridge"
    }
}
