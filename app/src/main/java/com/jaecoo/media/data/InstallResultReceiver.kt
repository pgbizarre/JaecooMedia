package com.jaecoo.media.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

sealed interface InstallSessionEvent {
    data class NeedUserConfirm(val confirmIntent: Intent) : InstallSessionEvent
    data object Success : InstallSessionEvent
    data class Failure(val message: String) : InstallSessionEvent
}

object InstallEventBus {
    private val _events = MutableSharedFlow<InstallSessionEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<InstallSessionEvent> = _events.asSharedFlow()

    fun emit(event: InstallSessionEvent) {
        _events.tryEmit(event)
    }
}

data class ServicePackageOpResult(
    val requestId: String,
    val packageName: String,
    val success: Boolean,
    val message: String? = null
)

object ServicePackageOpBus {
    private val _results = MutableSharedFlow<ServicePackageOpResult>(extraBufferCapacity = 32)
    val results: SharedFlow<ServicePackageOpResult> = _results.asSharedFlow()

    fun emit(result: ServicePackageOpResult) {
        _results.tryEmit(result)
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        if (intent.action == ACTION_SERVICE_PACKAGE_OP) {
            val requestId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
            val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    runCatching {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmIntent)
                    }
                }
                return
            }
            val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            ServicePackageOpBus.emit(
                ServicePackageOpResult(
                    requestId = requestId,
                    packageName = pkg,
                    success = status == PackageInstaller.STATUS_SUCCESS,
                    message = msg
                )
            )
            return
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    InstallEventBus.emit(InstallSessionEvent.NeedUserConfirm(confirmIntent))
                } else {
                    InstallEventBus.emit(
                        InstallSessionEvent.Failure("ระบบไม่ส่งหน้าต่างยืนยันการติดตั้ง กรุณาอนุญาตสิทธิ์ Dhizuku เพื่ออัปเดตอัตโนมัติ")
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "อัปเดต JaecooMedia สำเร็จ!", Toast.LENGTH_SHORT).show()
                InstallEventBus.emit(InstallSessionEvent.Success)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        OtaPostUpdateHelper.handlePostUpdate(context, allowRelaunch = true)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                InstallEventBus.emit(InstallSessionEvent.Failure("ยกเลิกการติดตั้งแล้ว"))
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "รหัส $status"
                Toast.makeText(context, "ติดตั้งไม่สำเร็จ: $msg", Toast.LENGTH_LONG).show()
                InstallEventBus.emit(
                    InstallSessionEvent.Failure("ติดตั้งไม่สำเร็จ ($msg) — แนะนำอนุญาตสิทธิ์ Dhizuku แล้วกดติดตั้งใหม่")
                )
            }
        }
    }

    companion object {
        const val ACTION_SERVICE_PACKAGE_OP = "com.jaecoo.media.SERVICE_PACKAGE_OP"
        const val EXTRA_REQUEST_ID = "service_request_id"
        const val EXTRA_PACKAGE_NAME = "service_package_name"
    }
}
