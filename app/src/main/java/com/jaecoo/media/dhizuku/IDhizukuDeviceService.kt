package com.jaecoo.media.dhizuku

import android.os.Binder
import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import android.os.ParcelFileDescriptor

interface IDhizukuDeviceService : IInterface {
    fun ping(): Boolean
    fun getHiddenPackages(packages: Array<String>): Array<String>
    fun setPackageHidden(packageName: String, hidden: Boolean): String
    fun stopPackage(packageName: String): String
    fun installApkFromFd(pfd: ParcelFileDescriptor, size: Long, selfPackage: String): String
    fun setWifiEnabled(enable: Boolean): String
    fun connectWifi(ssid: String, security: String, password: String): String
    fun getWifiStatus(): String
    fun getScanResults(): String
    fun refreshHomeState(selfPackage: String): String

    abstract class Stub : Binder(), IDhizukuDeviceService {
        init {
            attachInterface(this, DESCRIPTOR)
        }

        override fun asBinder(): IBinder = this

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return when (code) {
                INTERFACE_TRANSACTION -> {
                    reply?.writeString(DESCRIPTOR)
                    true
                }
                TRANSACTION_PING -> {
                    data.enforceInterface(DESCRIPTOR)
                    val res = ping()
                    reply?.writeNoException()
                    reply?.writeInt(if (res) 1 else 0)
                    true
                }
                TRANSACTION_GET_HIDDEN -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkgs = data.createStringArray()?.filterNotNull()?.toTypedArray() ?: emptyArray()
                    val res = getHiddenPackages(pkgs)
                    reply?.writeNoException()
                    reply?.writeStringArray(res)
                    true
                }
                TRANSACTION_SET_HIDDEN -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val hidden = data.readInt() != 0
                    val res = setPackageHidden(pkg, hidden)
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_STOP_PKG -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pkg = data.readString().orEmpty()
                    val res = stopPackage(pkg)
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_INSTALL_APK -> {
                    data.enforceInterface(DESCRIPTOR)
                    val pfd = if (data.readInt() != 0) {
                        ParcelFileDescriptor.CREATOR.createFromParcel(data)
                    } else null
                    val size = data.readLong()
                    val selfPkg = data.readString().orEmpty()
                    val res = if (pfd != null) {
                        pfd.use { installApkFromFd(it, size, selfPkg) }
                    } else {
                        "ERR:null pfd"
                    }
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_SET_WIFI -> {
                    data.enforceInterface(DESCRIPTOR)
                    val enable = data.readInt() != 0
                    val res = setWifiEnabled(enable)
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_CONNECT_WIFI -> {
                    data.enforceInterface(DESCRIPTOR)
                    val ssid = data.readString().orEmpty()
                    val sec = data.readString().orEmpty()
                    val pw = data.readString().orEmpty()
                    val res = connectWifi(ssid, sec, pw)
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_GET_WIFI_STATUS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val res = getWifiStatus()
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_GET_SCAN_RESULTS -> {
                    data.enforceInterface(DESCRIPTOR)
                    val res = getScanResults()
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                TRANSACTION_REFRESH_HOME -> {
                    data.enforceInterface(DESCRIPTOR)
                    val selfPkg = data.readString().orEmpty()
                    val res = refreshHomeState(selfPkg)
                    reply?.writeNoException()
                    reply?.writeString(res)
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }

        private class Proxy(private val remote: IBinder) : IDhizukuDeviceService {
            override fun asBinder(): IBinder = remote

            override fun ping(): Boolean {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(TRANSACTION_PING, data, reply, 0)
                    reply.readException()
                    reply.readInt() != 0
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun getHiddenPackages(packages: Array<String>): Array<String> {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeStringArray(packages)
                    remote.transact(TRANSACTION_GET_HIDDEN, data, reply, 0)
                    reply.readException()
                    reply.createStringArray()?.filterNotNull()?.toTypedArray() ?: emptyArray()
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun setPackageHidden(packageName: String, hidden: Boolean): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(packageName)
                    data.writeInt(if (hidden) 1 else 0)
                    remote.transact(TRANSACTION_SET_HIDDEN, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun stopPackage(packageName: String): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(packageName)
                    remote.transact(TRANSACTION_STOP_PKG, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun installApkFromFd(pfd: ParcelFileDescriptor, size: Long, selfPackage: String): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeInt(1)
                    pfd.writeToParcel(data, 0)
                    data.writeLong(size)
                    data.writeString(selfPackage)
                    remote.transact(TRANSACTION_INSTALL_APK, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun setWifiEnabled(enable: Boolean): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeInt(if (enable) 1 else 0)
                    remote.transact(TRANSACTION_SET_WIFI, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun connectWifi(ssid: String, security: String, password: String): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(ssid)
                    data.writeString(security)
                    data.writeString(password)
                    remote.transact(TRANSACTION_CONNECT_WIFI, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun getWifiStatus(): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(TRANSACTION_GET_WIFI_STATUS, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun getScanResults(): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    remote.transact(TRANSACTION_GET_SCAN_RESULTS, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: ""
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun refreshHomeState(selfPackage: String): String {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                return try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.writeString(selfPackage)
                    remote.transact(TRANSACTION_REFRESH_HOME, data, reply, 0)
                    reply.readException()
                    reply.readString() ?: "ERR:empty reply"
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }
        }

        companion object {
            private const val DESCRIPTOR = "com.jaecoo.media.dhizuku.IDhizukuDeviceService"
            private const val TRANSACTION_PING = FIRST_CALL_TRANSACTION
            private const val TRANSACTION_GET_HIDDEN = FIRST_CALL_TRANSACTION + 1
            private const val TRANSACTION_SET_HIDDEN = FIRST_CALL_TRANSACTION + 2
            private const val TRANSACTION_STOP_PKG = FIRST_CALL_TRANSACTION + 3
            private const val TRANSACTION_INSTALL_APK = FIRST_CALL_TRANSACTION + 4
            private const val TRANSACTION_SET_WIFI = FIRST_CALL_TRANSACTION + 5
            private const val TRANSACTION_CONNECT_WIFI = FIRST_CALL_TRANSACTION + 6
            private const val TRANSACTION_GET_WIFI_STATUS = FIRST_CALL_TRANSACTION + 7
            private const val TRANSACTION_GET_SCAN_RESULTS = FIRST_CALL_TRANSACTION + 8
            private const val TRANSACTION_REFRESH_HOME = FIRST_CALL_TRANSACTION + 9

            fun asInterface(obj: IBinder?): IDhizukuDeviceService {
                val iin = obj?.queryLocalInterface(DESCRIPTOR)
                if (iin is IDhizukuDeviceService) return iin
                return Proxy(requireNotNull(obj) { "Dhizuku service binder is null" })
            }
        }
    }
}
