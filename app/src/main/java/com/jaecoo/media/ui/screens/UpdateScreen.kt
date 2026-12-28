package com.jaecoo.media.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.jaecoo.media.BuildConfig
import com.jaecoo.media.R
import com.jaecoo.media.data.ServiceCenterUiState
import com.jaecoo.media.data.ServiceCleanMode
import com.jaecoo.media.data.WifiScanNetwork
import com.jaecoo.media.data.WifiUiState
import com.jaecoo.media.dhizuku.AppRunState
import com.jaecoo.media.dhizuku.DhizukuStatus
import com.jaecoo.media.dhizuku.ManagedAppItem
import com.jaecoo.media.i18n.AppLang
import com.jaecoo.media.i18n.AppLangManager
import com.jaecoo.media.i18n.LocalAppLang
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.player.PlayerManager
import com.jaecoo.media.player.PlayerUiState
import com.jaecoo.media.player.YouTubeStartQualityMode
import com.jaecoo.media.remote.QrCodeHelper
import com.jaecoo.media.remote.WebRemoteStatus
import com.jaecoo.media.ui.AppFilterMode
import com.jaecoo.media.ui.AppManagerUiState
import com.jaecoo.media.ui.UpdaterUiState
import com.jaecoo.media.ui.SettingsSubTab
import com.jaecoo.media.ui.theme.AccentBlue
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary
import com.jaecoo.media.ui.theme.YouTubeRed
import java.io.File
import kotlin.math.roundToInt

@Composable
fun UpdateScreen(
    uiState: UpdaterUiState,
    selectedSubTab: SettingsSubTab,
    onSelectSubTab: (SettingsSubTab) -> Unit,
    playerState: PlayerUiState,
    dhizukuStatus: DhizukuStatus,
    isDirectOwner: Boolean,
    hasUsageAccess: Boolean,
    wifiUiState: WifiUiState,
    serviceCenterUi: ServiceCenterUiState,
    appManagerUi: AppManagerUiState,
    managedApps: List<ManagedAppItem>,
    webRemoteStatus: WebRemoteStatus,
    onUrlChange: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadAndInstall: (onReadyToInstall: (File) -> Unit) -> Unit,
    onLaunchInstaller: (File) -> Unit,
    onSaveToDownloads: (File) -> Unit,
    onRefreshDhizuku: () -> Unit,
    onRequestDhizukuPermission: () -> Unit,
    onOpenDhizukuApp: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onAppSearchChange: (String) -> Unit,
    onAppFilterChange: (AppFilterMode) -> Unit,
    onToggleAppVisibility: (ManagedAppItem, Boolean) -> Unit,
    onForceStopApp: (ManagedAppItem) -> Unit,
    onDismissAppBanner: () -> Unit,
    onRefreshHomeLauncher: () -> Unit,
    onSetRefreshLauncherAfterUpdate: (Boolean) -> Unit,
    onRebootDevice: () -> Unit,
    onSetAudioGainDb: (Int) -> Unit,
    onSetSystemVolumePercent: (Int) -> Unit,
    onStepSystemVolume: (Int) -> Unit,
    onRefreshSystemVolume: () -> Unit,
    onSetAutoSystemVolume: (Boolean, Int?) -> Unit,
    onSetYouTubeStartQualityMode: (YouTubeStartQualityMode) -> Unit,
    onRefreshServiceCenter: () -> Unit,
    onCreateServiceBackup: (Set<String>?) -> Unit,
    onPrepareForServiceCenter: (ServiceCleanMode, Boolean, Set<String>?) -> Unit,
    onFactoryResetCar: (Boolean, Set<String>?) -> Unit,
    onRestoreHiddenFromService: () -> Unit,
    onRestoreServiceFromLatest: () -> Unit,
    onDismissServiceBanner: () -> Unit,
    onRefreshWifi: () -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, security: String, password: String) -> Unit,
    onSetAutoEnableWifi: (Boolean) -> Unit,
    onSetAutoPromptWifiIfStopped: (Boolean) -> Unit,
    onSetAutoConnectPreferredWifi: (Boolean) -> Unit,
    onSavePreferredWifi: (ssid: String, security: String, password: String) -> Unit,
    onOpenSystemWifiSettings: () -> Unit,
    onDismissWifiBanner: () -> Unit,
    onToggleWebRemote: (Boolean) -> Unit,
    onRefreshWebRemote: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Sub-tab switcher inside Settings & Update (normal tabs on left, Buy Me a Coffee pinned on right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SubTabPill(
                    label = tr("Wi-Fi", "Wi-Fi"),
                    icon = Icons.Default.Wifi,
                    selected = selectedSubTab == SettingsSubTab.WIFI,
                    onClick = {
                        onRefreshWifi()
                        onSelectSubTab(SettingsSubTab.WIFI)
                    }
                )
                SubTabPill(
                    label = tr("เสียง/บูสต์", "Audio / EQ"),
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    selected = selectedSubTab == SettingsSubTab.AUDIO,
                    onClick = {
                        onRefreshSystemVolume()
                        onSelectSubTab(SettingsSubTab.AUDIO)
                    }
                )
                SubTabPill(
                    label = tr("ซ่อน/ปิดแอป", "Hide / Stop"),
                    icon = Icons.Default.VisibilityOff,
                    selected = selectedSubTab == SettingsSubTab.HIDE_APPS,
                    onClick = {
                        onRefreshDhizuku()
                        onSelectSubTab(SettingsSubTab.HIDE_APPS)
                    }
                )
                SubTabPill(
                    label = tr("เข้าศูนย์", "Service"),
                    icon = Icons.Default.Build,
                    selected = selectedSubTab == SettingsSubTab.SERVICE_CENTER,
                    onClick = {
                        onRefreshServiceCenter()
                        onRefreshWebRemote()
                        onSelectSubTab(SettingsSubTab.SERVICE_CENTER)
                    }
                )
                SubTabPill(
                    label = tr("อัปเดต v${BuildConfig.VERSION_NAME}", "Update v${BuildConfig.VERSION_NAME}"),
                    icon = Icons.Default.SystemUpdate,
                    selected = selectedSubTab == SettingsSubTab.OTA_UPDATE,
                    onClick = { onSelectSubTab(SettingsSubTab.OTA_UPDATE) }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            LanguageTogglePill()

            Spacer(modifier = Modifier.width(6.dp))

            BuyMeCoffeeTabPill(
                selected = selectedSubTab == SettingsSubTab.BUY_ME_COFFEE,
                onClick = { onSelectSubTab(SettingsSubTab.BUY_ME_COFFEE) }
            )
        }

        when (selectedSubTab) {
            SettingsSubTab.HIDE_APPS -> {
                DhizukuHideAppsSection(
                    dhizukuStatus = dhizukuStatus,
                    isDirectOwner = isDirectOwner,
                    hasUsageAccess = hasUsageAccess,
                    appManagerUi = appManagerUi,
                    apps = managedApps,
                    onRefresh = onRefreshDhizuku,
                    onRequestPermission = onRequestDhizukuPermission,
                    onOpenDhizuku = onOpenDhizukuApp,
                    onOpenUsageAccess = onOpenUsageAccess,
                    onSearchChange = onAppSearchChange,
                    onFilterChange = onAppFilterChange,
                    onToggleVisibility = onToggleAppVisibility,
                    onForceStop = onForceStopApp,
                    onRefreshHomeLauncher = onRefreshHomeLauncher,
                    onDismissBanner = onDismissAppBanner
                )
            }
            SettingsSubTab.WIFI -> {
                WifiSettingsSection(
                    wifiState = wifiUiState,
                    dhizukuReady = dhizukuStatus == DhizukuStatus.READY,
                    isDirectOwner = isDirectOwner,
                    onOpenDhizuku = onOpenDhizukuApp,
                    onRefresh = onRefreshWifi,
                    onToggleWifi = onToggleWifi,
                    onScanWifi = onScanWifi,
                    onConnectWifi = onConnectWifi,
                    onSetAutoEnableWifi = onSetAutoEnableWifi,
                    onSetAutoPromptWifiIfStopped = onSetAutoPromptWifiIfStopped,
                    onSetAutoConnectPreferred = onSetAutoConnectPreferredWifi,
                    onSavePreferred = onSavePreferredWifi,
                    onOpenSystemSettings = onOpenSystemWifiSettings,
                    onDismissBanner = onDismissWifiBanner
                )
            }
            SettingsSubTab.AUDIO -> {
                AudioSettingsSection(
                    playerState = playerState,
                    onSetAudioGainDb = onSetAudioGainDb,
                    onSetSystemVolumePercent = onSetSystemVolumePercent,
                    onStepSystemVolume = onStepSystemVolume,
                    onRefreshSystemVolume = onRefreshSystemVolume,
                    onSetAutoSystemVolume = onSetAutoSystemVolume,
                    onSetYouTubeStartQualityMode = onSetYouTubeStartQualityMode
                )
            }
            SettingsSubTab.SERVICE_CENTER -> {
                ServiceCenterSection(
                    serviceState = serviceCenterUi,
                    webRemoteStatus = webRemoteStatus,
                    isDirectOwner = isDirectOwner,
                    onRefresh = onRefreshServiceCenter,
                    onCreateBackup = onCreateServiceBackup,
                    onPrepareForService = onPrepareForServiceCenter,
                    onFactoryResetCar = onFactoryResetCar,
                    onRestoreHidden = onRestoreHiddenFromService,
                    onRestoreFromLatest = onRestoreServiceFromLatest,
                    onDismissBanner = onDismissServiceBanner
                )
            }
            SettingsSubTab.OTA_UPDATE -> {
                OtaUpdateSection(
                    uiState = uiState,
                    dhizukuReady = dhizukuStatus == DhizukuStatus.READY,
                    isDirectOwner = isDirectOwner,
                    onUrlChange = onUrlChange,
                    onCheckUpdate = onCheckUpdate,
                    onDownloadAndInstall = onDownloadAndInstall,
                    onLaunchInstaller = onLaunchInstaller,
                    onSaveToDownloads = onSaveToDownloads,
                    onRefreshHomeLauncher = onRefreshHomeLauncher,
                    onSetRefreshLauncherAfterUpdate = onSetRefreshLauncherAfterUpdate,
                    onRebootDevice = onRebootDevice,
                    onOpenDhizuku = onOpenDhizukuApp,
                    onRefreshDhizuku = onRefreshDhizuku
                )
            }
            SettingsSubTab.BUY_ME_COFFEE -> {
                BuyMeCoffeeSection()
            }
        }
    }
}

@Composable
private fun SubTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AccentCyan else BorderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) Color(0xFF102A3D) else SurfaceElevated
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) AccentCyan else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = if (selected) Color.White else TextSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DhizukuHideAppsSection(
    dhizukuStatus: DhizukuStatus,
    isDirectOwner: Boolean,
    hasUsageAccess: Boolean,
    appManagerUi: AppManagerUiState,
    apps: List<ManagedAppItem>,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenDhizuku: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppFilterMode) -> Unit,
    onToggleVisibility: (ManagedAppItem, Boolean) -> Unit,
    onForceStop: (ManagedAppItem) -> Unit,
    onRefreshHomeLauncher: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var confirmSystemApp by remember { mutableStateOf<Pair<ManagedAppItem, Boolean>?>(null) }

    confirmSystemApp?.let { (target, isForceStopAction) ->
        AlertDialog(
            onDismissRequest = { confirmSystemApp = null },
            containerColor = SurfaceDark,
            title = {
                Text(tr("ระวัง: นี่คือแอประบบ!", "Warning: System App!"), color = FavoriteGold, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    if (isForceStopAction) {
                        tr(
                            "\"${target.label}\" (${target.packageName}) เป็นแอประบบ ต้องการบังคับปิด (Force Stop) แอปนี้ใช่ไหมครับ?",
                            "\"${target.label}\" (${target.packageName}) is a system app. Force Stop it now?"
                        )
                    } else {
                        tr(
                            "\"${target.label}\" (${target.packageName}) เป็นแอประบบของรถ หากปิดผิดตัวอาจกระทบการทำงานของหน้าจอหรือแอร์ได้ ต้องการซ่อนแอปนี้ใช่ไหมครับ?",
                            "\"${target.label}\" (${target.packageName}) is a vehicle system app. Hiding critical apps may affect display or A/C. Hide it anyway?"
                        )
                    },
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmSystemApp = null
                        if (isForceStopAction) {
                            onForceStop(target)
                        } else {
                            onToggleVisibility(target, false)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed)
                ) {
                    Text(
                        if (isForceStopAction) tr("ยืนยัน Force Stop", "Confirm Force Stop") else tr("ยืนยันซ่อน", "Confirm Hide"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSystemApp = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Dhizuku Status Card
        val statusColor = when (dhizukuStatus) {
            DhizukuStatus.READY -> Color(0xFF0E2A1B)
            DhizukuStatus.NEED_PERMISSION -> Color(0xFF33260B)
            else -> Color(0xFF3B1518)
        }
        val borderColor = when (dhizukuStatus) {
            DhizukuStatus.READY -> Color(0xFF22C55E)
            DhizukuStatus.NEED_PERMISSION -> FavoriteGold
            else -> YouTubeRed
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp),
            color = statusColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (dhizukuStatus == DhizukuStatus.READY) {
                        Icons.Default.CheckCircle
                    } else {
                        Icons.Default.Warning
                    },
                    contentDescription = null,
                    tint = borderColor,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isDirectOwner -> tr(
                                "JaecooMedia เป็น Device Owner โดยตรง (สมบูรณ์)",
                                "JaecooMedia is Direct Device Owner (Full Control)"
                            )
                            dhizukuStatus == DhizukuStatus.READY -> tr(
                                "Dhizuku พร้อมใช้งาน (Device Owner ถาวร)",
                                "Dhizuku Ready (Persistent Device Owner)"
                            )
                            dhizukuStatus == DhizukuStatus.NEED_PERMISSION -> tr(
                                "ยังไม่ได้อนุญาตสิทธิ์ให้ JaecooMedia",
                                "Permission Not Granted to JaecooMedia"
                            )
                            dhizukuStatus == DhizukuStatus.NOT_DEVICE_OWNER -> tr(
                                "Dhizuku ยังไม่ได้ตั้งเป็น Device Owner",
                                "Dhizuku Not Set as Device Owner"
                            )
                            else -> tr(
                                "ยังไม่ได้ติดตั้งแอป Dhizuku",
                                "Dhizuku App Not Installed"
                            )
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = when {
                            isDirectOwner -> tr(
                                "ทำงานเองโดยตรงทั้งเปิด Wi-Fi, ซ่อนแอป และอัปเดตเงียบหลังรีบูต",
                                "Direct control over auto Wi-Fi, app hiding & silent updates across reboots"
                            )
                            dhizukuStatus == DhizukuStatus.READY -> tr(
                                "ทำงานถาวรหลังรีบูต (แนะนำโอนสิทธิ์ใน Dhizuku > Activation by Dhizuku ให้ JaecooMedia เพื่อเปิด Wi-Fi อัตโนมัติได้)",
                                "Persistent across reboots (Tip: transfer Device Owner to JaecooMedia in Dhizuku > Activation by Dhizuku for auto Wi-Fi)"
                            )
                            dhizukuStatus == DhizukuStatus.NEED_PERMISSION -> tr("กดปุ่ม \"ขอสิทธิ์\" เพื่ออนุญาตให้ JaecooMedia ใช้ Dhizuku", "Tap \"Grant\" to allow JaecooMedia to use Dhizuku")
                            dhizukuStatus == DhizukuStatus.NOT_DEVICE_OWNER -> tr("เปิดแอป Dhizuku หรือตั้งค่า dpm set-device-owner ผ่าน ADB ครั้งเดียว", "Open Dhizuku or configure dpm set-device-owner once via ADB")
                            else -> tr("กรุณาติดตั้ง Dhizuku ก่อนใช้งานฟังก์ชันซ่อนแอป", "Please install Dhizuku before using app hiding")
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }

                when (dhizukuStatus) {
                    DhizukuStatus.NEED_PERMISSION -> {
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = FavoriteGold)
                        ) {
                            Text(tr("ขอสิทธิ์", "Grant"), color = Color(0xFF1F1600), fontWeight = FontWeight.Bold)
                        }
                    }
                    DhizukuStatus.NOT_DEVICE_OWNER -> {
                        Button(
                            onClick = onOpenDhizuku,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                        ) {
                            Text(tr("เปิด Dhizuku", "Open Dhizuku"), color = Color.White, fontSize = 12.sp)
                        }
                    }
                    else -> Unit
                }

                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = tr("รีเฟรชสถานะ", "Refresh status"), tint = AccentCyan)
                }
            }
        }

        if (!hasUsageAccess) {
            OutlinedButton(
                onClick = onOpenUsageAccess,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = tr("เปิดสิทธิ์เช็กแอปที่เปิดอยู่", "Grant Usage Access"),
                    color = FavoriteGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val activeCount = appManagerUi.apps.count { it.runState == AppRunState.ACTIVE_NOW }
        val idleCount = appManagerUi.apps.count { it.runState == AppRunState.BACKGROUND_IDLE }
        val stoppedCount = appManagerUi.apps.count { it.runState == AppRunState.STOPPED }
        val hiddenCount = appManagerUi.apps.count { it.runState == AppRunState.HIDDEN }
        Text(
            text = tr(
                "สถานะแอปทั้งหมด: กำลังเปิด/ใช้งาน $activeCount • เปิดค้าง/พร้อมทำงาน $idleCount • ปิดแล้ว $stoppedCount • ซ่อนอยู่ $hiddenCount",
                "Apps: Active $activeCount • Idle $idleCount • Stopped $stoppedCount • Hidden $hiddenCount"
            ),
            color = TextSecondary,
            fontSize = 11.sp
        )

        val banner = appManagerUi.errorMessage ?: appManagerUi.statusMessage
        if (banner != null) {
            val isErr = appManagerUi.errorMessage != null
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismissBanner() },
                shape = RoundedCornerShape(10.dp),
                color = if (isErr) Color(0xFF7F1D1D) else Color(0xFF102A3D)
            ) {
                Text(
                    text = banner,
                    color = if (isErr) Color.White else AccentCyan,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Search & Filter Chips
        OutlinedTextField(
            value = appManagerUi.searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text(tr("ค้นหาชื่อแอป หรือ package...", "Search app name or package..."), color = TextSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentCyan,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = SurfaceDark,
                unfocusedContainerColor = SurfaceDark,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AppFilterMode.entries) { mode ->
                val selected = appManagerUi.filterMode == mode
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(mode) },
                    label = {
                        Text(
                            text = tr(mode.label, mode.labelEn),
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentBlue,
                        selectedLabelColor = Color.White,
                        containerColor = SurfaceElevated,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        if (appManagerUi.filterMode == AppFilterMode.ALL) {
            Text(
                text = tr(
                    "คำแนะนำ: หลีกเลี่ยงการซ่อนแอประบบของรถ / แอร์ / Launcher เพื่อป้องกันปัญหาหน้าจอ",
                    "Tip: Avoid hiding vehicle system / A/C / Launcher apps to prevent display issues."
                ),
                color = FavoriteGold,
                fontSize = 12.sp
            )
        }

        if (appManagerUi.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentCyan)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(apps, key = { it.packageName }) { item ->
                    ManagedAppRow(
                        item = item,
                        isBusy = appManagerUi.togglingPackage == item.packageName,
                        canModify = dhizukuStatus == DhizukuStatus.READY && !item.isProtected,
                        onToggle = { wantVisible ->
                            if (!wantVisible && item.isSystemApp) {
                                confirmSystemApp = item to false
                            } else {
                                onToggleVisibility(item, wantVisible)
                            }
                        },
                        onForceStop = {
                            if (item.isSystemApp) {
                                confirmSystemApp = item to true
                            } else {
                                onForceStop(item)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ManagedAppRow(
    item: ManagedAppItem,
    isBusy: Boolean,
    canModify: Boolean,
    onToggle: (Boolean) -> Unit,
    onForceStop: () -> Unit
) {
    val iconBitmap = remember(item.packageName) {
        runCatching { item.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = when {
                    !item.isEnabled -> YouTubeRed
                    item.runState == AppRunState.ACTIVE_NOW -> Color(0xFF22C55E).copy(alpha = 0.6f)
                    else -> BorderSubtle
                },
                shape = RoundedCornerShape(12.dp)
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (!item.isEnabled) Color(0xFF1F1316) else SurfaceDark
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = item.label,
                        modifier = Modifier.size(36.dp)
                    )
                } else {
                    Icon(Icons.Default.Apps, contentDescription = null, tint = AccentCyan)
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.label,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isProtected) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = tr("ล็อกป้องกัน", "Protected"),
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = item.packageName,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val (runLabel, runColor) = when (item.runState) {
                    AppRunState.ACTIVE_NOW -> {
                        val suffix = item.lastActiveMinutes?.let { m ->
                            if (m == 0) tr(" (กำลังใช้อยู่)", " (In use)") else tr(" (${m} นาทีก่อน)", " (${m}m ago)")
                        }.orEmpty()
                        tr("● เปิดอยู่$suffix", "● Active$suffix") to Color(0xFF22C55E)
                    }
                    AppRunState.BACKGROUND_IDLE -> {
                        val suffix = item.lastActiveMinutes?.let { m -> tr(" (${m} นาทีก่อน)", " (${m}m ago)") }.orEmpty()
                        tr("◐ เปิดค้าง / พร้อมทำงาน$suffix", "◐ Idle / Ready$suffix") to AccentCyan
                    }
                    AppRunState.STOPPED -> tr("■ ปิดอยู่ (ถูกหยุดแล้ว)", "■ Stopped") to TextSecondary
                    AppRunState.HIDDEN -> tr("ซ่อนจากหน้า Home", "Hidden from Home") to YouTubeRed
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = runLabel,
                        color = runColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.isSystemApp) {
                        Text(
                            text = tr("• แอประบบ", "• System App"),
                            color = FavoriteGold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = AccentCyan)
            } else {
                if (canModify) {
                    IconButton(
                        onClick = onForceStop,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF3B1518))
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = "Force Stop",
                            tint = YouTubeRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Switch(
                    checked = item.isEnabled,
                    onCheckedChange = { wantVisible -> onToggle(wantVisible) },
                    enabled = canModify,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = AccentBlue,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = YouTubeRed,
                        disabledCheckedThumbColor = Color(0xFFCBD5E1),
                        disabledCheckedTrackColor = AccentBlue.copy(alpha = 0.45f),
                        disabledUncheckedThumbColor = Color(0xFFCBD5E1),
                        disabledUncheckedTrackColor = YouTubeRed.copy(alpha = 0.45f)
                    )
                )
            }
        }
    }
}

@Composable
fun WebRemoteSection(
    status: WebRemoteStatus,
    onToggle: (Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    val primaryUrl = status.urls.firstOrNull()
    val qrBitmap = remember(primaryUrl) {
        primaryUrl?.let { QrCodeHelper.generateQrBitmap(it, 480)?.asImageBitmap() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, if (status.isRunning) AccentCyan else BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.QrCode2,
                    contentDescription = null,
                    tint = if (status.isRunning) AccentCyan else TextSecondary,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(
                            "เว็บรีโมตสำหรับ มือถือ (ผ่านทาง IP Address)",
                            "Mobile Web Remote (via IP Address)"
                        ),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (status.isRunning) {
                            tr("เปิดทำงานอยู่ (Port ${status.port})", "Active (Port ${status.port})")
                        } else {
                            tr("ปิดอยู่", "Off")
                        },
                        color = if (status.isRunning) AccentCyan else TextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = tr("รีเฟรช IP", "Refresh IP"), tint = AccentCyan)
                }
                Switch(
                    checked = status.isRunning,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = AccentBlue,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = SurfaceElevated
                    )
                )
            }
        }

        status.errorMessage?.let { err ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF7F1D1D)
            ) {
                Text(text = err, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
        }

        if (status.isRunning) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (qrBitmap != null && primaryUrl != null) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = tr("QR Code สำหรับเปิดรีโมตบนมือถือ", "QR Code for Mobile Web Remote"),
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Text(
                            text = primaryUrl,
                            color = AccentCyan,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (status.urls.size > 1) {
                            Text(
                                text = tr(
                                    "ลิงก์สำรอง: ${status.urls.drop(1).joinToString(" , ")}",
                                    "Alternate URL: ${status.urls.drop(1).joinToString(" , ")}"
                                ),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Text(
                            text = tr(
                                "ยังไม่พบ IP ของ Wi-Fi / Hotspot\nกรุณาต่อจอรถเข้ากับ Hotspot ของมือถือ หรือ Wi-Fi เดียวกัน แล้วกดปุ่มรีเฟรชด้านบน",
                                "Wi-Fi / Hotspot IP not found yet.\nConnect your head unit to your mobile Hotspot or the same Wi-Fi, then tap Refresh above."
                            ),
                            color = FavoriteGold,
                            fontSize = 14.sp
                        )
                    }

                    Text(
                        text = tr(
                            "วิธีใช้จากมือถือ:\n" +
                                "1. ให้รถกับมือถืออยู่ใน Wi-Fi หรือ Personal Hotspot วงเดียวกัน\n" +
                                "2. เปิดกล้องมือถือสแกน QR Code (หรือพิมพ์ลิงก์ด้านบนในเบราว์เซอร์มือถือ)\n" +
                                "3. สั่งเปลี่ยนช่อง M3U, พิมพ์ค้นหา YouTube, ย่อ Popup หรือปิดเสียงได้ทันที",
                            "How to use from mobile:\n" +
                                "1. Connect your car head unit and mobile to the same Wi-Fi or Personal Hotspot.\n" +
                                "2. Scan the QR Code with your mobile camera (or open the URL above in your mobile browser).\n" +
                                "3. Switch M3U channels, search YouTube, minimize Popup, or mute/adjust volume anytime."
                        ),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(110.dp))
    }
}

@Composable
private fun AudioSettingsSection(
    playerState: PlayerUiState,
    onSetAudioGainDb: (Int) -> Unit,
    onSetSystemVolumePercent: (Int) -> Unit,
    onStepSystemVolume: (Int) -> Unit,
    onRefreshSystemVolume: () -> Unit,
    onSetAutoSystemVolume: (Boolean, Int?) -> Unit,
    onSetYouTubeStartQualityMode: (YouTubeStartQualityMode) -> Unit
) {
    val gainDb = playerState.audioGainDb
    val gainLabel = when {
        gainDb > 0 -> tr("บูสต์เสียง +$gainDb dB (ดังเกิน 100%)", "Boost +$gainDb dB (Above 100%)")
        gainDb < 0 -> tr("ลดเสียง $gainDb dB (เฉพาะแอปนี้)", "Cut $gainDb dB (App only)")
        else -> tr("ปกติ (0 dB / 100%)", "Normal (0 dB / 100%)")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 0: YouTube Smooth Start Quality Mode
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr(
                        "ความชัดเริ่มต้น YouTube (แก้ปัญหาค้างช่วง ~10 วินาทีแรก)",
                        "YouTube Initial Quality (Fixes ~10s Startup Stutter)"
                    ),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "ปรับการเชื่อมต่อแบบ HTTP/2 Connection Pool + บัฟเฟอร์ล่วงหน้าให้ลื่นขึ้น และเลือกวิธีไต่ความชัดตอนเริ่มคลิป:",
                        "Optimized HTTP/2 Connection Pool + pre-buffering for smoother playback. Choose initial quality behavior:"
                    ),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    YouTubeStartQualityMode.entries.forEach { mode ->
                        val selected = playerState.youtubeStartQualityMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCyan else BorderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSetYouTubeStartQualityMode(mode) },
                            color = if (selected) Color(0xFF102A3D) else SurfaceElevated
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tr(mode.label, mode.labelEn),
                                    color = if (selected) AccentCyan else TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = AccentCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Card 1: App Pre-Amp Gain (LoudnessEnhancer + volume attenuation)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("บูสต์ / ลดความดังเฉพาะแอป (Pre-Amp)", "App Volume Boost / Cut (Pre-Amp)"),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = gainLabel,
                            color = when {
                                gainDb > 0 -> AccentCyan
                                gainDb < 0 -> FavoriteGold
                                else -> TextSecondary
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(onClick = { onSetAudioGainDb(0) }) {
                        Text(tr("รีเซ็ต 0 dB", "Reset 0 dB"), color = TextPrimary, fontSize = 12.sp)
                    }
                }

                Slider(
                    value = gainDb.toFloat(),
                    onValueChange = { v -> onSetAudioGainDb(v.roundToInt()) },
                    valueRange = PlayerManager.MIN_GAIN_DB.toFloat()..PlayerManager.MAX_GAIN_DB.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCyan,
                        activeTrackColor = if (gainDb >= 0) AccentCyan else FavoriteGold,
                        inactiveTrackColor = SurfaceElevated
                    )
                )

                val presets = listOf(-12, -6, 0, 6, 12, 18, 24, 30)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(presets) { db ->
                        val selected = gainDb == db
                        FilterChip(
                            selected = selected,
                            onClick = { onSetAudioGainDb(db) },
                            label = {
                                Text(
                                    text = if (db > 0) "+$db dB" else if (db == 0) tr("0 dB (ปกติ)", "0 dB (Normal)") else "$db dB",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentBlue,
                                selectedLabelColor = Color.White,
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }

                Text(
                    text = tr(
                        "• ค่าบวก (+1 ถึง +30 dB) ใช้ตัวประมวลผลเสียง PCM Pre-Amp เร่งเสียงในซอฟต์แวร์โดยตรง (พร้อมตัวกันเสียงแตก Soft Limiter) จึงดังขึ้นชัดเจนแม้วิทยุรถบล็อกตัวเร่งเสียงของ Android\n• แนะนำ +12 ถึง +24 dB สำหรับคลิปเสียงเบา (ปรับได้สูงสุดถึง +30 dB)\n• ค่าลบ (-24 ถึง -1 dB) ใช้หรี่เสียงเฉพาะ JaecooMedia ลงโดยไม่กระทบเสียงนำทาง/เสียงเตือนรถ",
                        "• Positive (+1 to +30 dB) applies PCM software pre-amp + soft limiter, louder even when head unit caps Android gain.\n• Recommended +12 to +24 dB for quiet videos (up to +30 dB).\n• Negative (-24 to -1 dB) lowers JaecooMedia only, leaving navigation & alerts untouched."
                    ),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        // Card 2: System Media Volume + Auto Volume on Startup
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val volFixed = playerState.isSystemVolumeFixed
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("ระดับเสียงมีเดียของรถ (System Media Volume)", "Car System Media Volume"),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (volFixed) {
                                tr("ปัจจุบัน: ${playerState.systemVolumePercent}% (ระบบรถล็อกค่านี้ไว้)", "Current: ${playerState.systemVolumePercent}% (locked by system)")
                            } else {
                                tr("ปัจจุบัน: ${playerState.systemVolumePercent}%", "Current: ${playerState.systemVolumePercent}%")
                            },
                            color = if (volFixed) FavoriteGold else AccentCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onStepSystemVolume(-10) },
                            enabled = !volFixed
                        ) {
                            Text("-10%", color = if (volFixed) TextSecondary else TextPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onStepSystemVolume(10) },
                            enabled = !volFixed
                        ) {
                            Text("+10%", color = if (volFixed) TextSecondary else AccentCyan, fontSize = 12.sp)
                        }
                        IconButton(onClick = onRefreshSystemVolume) {
                            Icon(Icons.Default.Refresh, contentDescription = tr("รีเฟรช", "Refresh"), tint = TextSecondary)
                        }
                    }
                }

                Slider(
                    value = playerState.systemVolumePercent.toFloat(),
                    onValueChange = { v -> onSetSystemVolumePercent(v.roundToInt()) },
                    valueRange = 0f..100f,
                    enabled = !volFixed,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentBlue,
                        activeTrackColor = AccentBlue,
                        inactiveTrackColor = SurfaceElevated
                    )
                )

                if (volFixed) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, FavoriteGold.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceElevated
                    ) {
                        Text(
                            text = tr(
                                "จอรถรุ่นนี้แยกคุมความดังลำโพงไว้ที่ระบบรถ (ปุ่มพวงมาลัย/ปุ่มบนจอรถ) และล็อกเสียง Android Media (STREAM_MUSIC) ไว้ที่ ${playerState.systemVolumePercent}% ตลอดเวลา จึงไม่สามารถเลื่อนหรือลดจากตรงนี้ได้ — แนะนำใช้แถบ \"บูสต์ / ลดความดังเฉพาะแอป (Pre-Amp)\" ด้านบนแทนครับ",
                                "This head unit controls speaker volume via vehicle hardware (steering wheel/screen controls) and locks Android Media (STREAM_MUSIC) at ${playerState.systemVolumePercent}%. Use the \"App Volume Boost / Cut (Pre-Amp)\" slider above instead."
                            ),
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("ตั้งระดับเสียงรถอัตโนมัติเมื่อเปิดแอป", "Auto-Set Car Volume on App Launch"),
                            color = if (volFixed) TextSecondary else TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (volFixed) {
                                tr(
                                    "ไม่ต้องเปิดใช้งานเพราะระบบรถล็อกเสียง Android ไว้คงที่แล้ว",
                                    "Not needed because your vehicle locks Android Media volume at a fixed level."
                                )
                            } else {
                                tr(
                                    "แก้ปัญหาจอรถรีเซ็ตเสียงลงต่ำหลังสตาร์ท เปิดแอปปุ๊บเด้งไปที่ ${playerState.targetSystemVolumePercent}% ทันที",
                                    "Automatically restores car volume to ${playerState.targetSystemVolumePercent}% when launching the app."
                                )
                            },
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = playerState.autoSystemVolumeEnabled,
                        enabled = !volFixed,
                        onCheckedChange = { enabled ->
                            onSetAutoSystemVolume(enabled, null)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AccentBlue
                        )
                    )
                }

                if (playerState.autoSystemVolumeEnabled && !volFixed) {
                    Column {
                        Text(
                            text = tr(
                                "ระดับเสียงเป้าหมายตอนเปิดแอป: ${playerState.targetSystemVolumePercent}%",
                                "Target volume on app launch: ${playerState.targetSystemVolumePercent}%"
                            ),
                            color = AccentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = playerState.targetSystemVolumePercent.toFloat(),
                            onValueChange = { v ->
                                onSetAutoSystemVolume(true, v.roundToInt().coerceIn(10, 100))
                            },
                            valueRange = 10f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = AccentCyan,
                                activeTrackColor = AccentCyan,
                                inactiveTrackColor = SurfaceElevated
                            )
                        )
                    }
                }
            }
        }

        // Card 3: Practical tips
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tr("ทำไมต้องกดเพิ่มเสียงเยอะ & วิธีตั้งให้สบายที่สุด", "Why Boost Audio & Recommended Setup"),
                    color = AccentCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "1. คลิป YouTube / IPTV มักมิกซ์เสียงเบากว่าวิทยุ/FM: แนะนำตั้ง Pre-Amp (PCM) บูสต์ไว้ที่ +12 dB ถึง +24 dB (สูงสุด +30 dB) ความดังจะพุ่งขึ้นมาใกล้เคียงวิทยุโดยมีตัวกันเสียงแตกในตัว\n2. ถ้าคลิปกดเปลี่ยนเสียงพากย์ได้: กดปุ่มรูปโลกข้างปุ่มความชัดใต้จอ YouTube เพื่อสลับแทร็กเสียง ไทย / ต้นฉบับ ได้ทันที\n3. บน Mobile Web Remote: มีปุ่มเพิ่ม/ลดทั้งเสียงรถและบูสต์ dB ให้กดจากเบาะหลังได้ตลอด",
                        "1. YouTube / IPTV streams are often mixed quieter than FM/Radio: set Pre-Amp (PCM) boost to +12 dB – +24 dB (max +30 dB) with built-in Soft Limiter.\n2. Multi-audio videos: tap the globe button next to quality under YouTube to switch audio tracks anytime.\n3. On Mobile Web Remote: adjust both head-unit volume and dB boost remotely from any seat."
                    ),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(110.dp))
    }
}

@Composable
private fun WifiSettingsSection(
    wifiState: WifiUiState,
    dhizukuReady: Boolean,
    isDirectOwner: Boolean,
    onOpenDhizuku: () -> Unit,
    onRefresh: () -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, security: String, password: String) -> Unit,
    onSetAutoEnableWifi: (Boolean) -> Unit,
    onSetAutoPromptWifiIfStopped: (Boolean) -> Unit,
    onSetAutoConnectPreferred: (Boolean) -> Unit,
    onSavePreferred: (ssid: String, security: String, password: String) -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var connectDialogNetwork by remember { mutableStateOf<WifiScanNetwork?>(null) }
    var dialogPassword by remember { mutableStateOf("") }
    var manualSsid by remember(wifiState.preferredSsid) { mutableStateOf(wifiState.preferredSsid) }
    var manualPass by remember(wifiState.preferredPassword) { mutableStateOf(wifiState.preferredPassword) }
    var prefSsid by remember(wifiState.preferredSsid) { mutableStateOf(wifiState.preferredSsid) }
    var prefPass by remember(wifiState.preferredPassword) { mutableStateOf(wifiState.preferredPassword) }

    connectDialogNetwork?.let { target ->
        AlertDialog(
            onDismissRequest = { connectDialogNetwork = null },
            containerColor = SurfaceDark,
            title = { Text(tr("เชื่อมต่อ Wi-Fi: ${target.ssid}", "Connect Wi-Fi: ${target.ssid}"), color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("ความปลอดภัย: ${target.security.uppercase()} • สัญญาณ ${target.rssi} dBm", "Security: ${target.security.uppercase()} • Signal ${target.rssi} dBm"),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    if (target.security != "open") {
                        OutlinedTextField(
                            value = dialogPassword,
                            onValueChange = { dialogPassword = it },
                            label = { Text(tr("รหัสผ่าน Wi-Fi", "Wi-Fi Password")) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(tr("เครือข่ายนี้ไม่มีรหัสผ่าน (Open)", "Open network (no password)"), color = AccentCyan, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val net = target
                        val pw = dialogPassword
                        connectDialogNetwork = null
                        onConnectWifi(net.ssid, net.security, pw)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                ) {
                    Text(tr("เชื่อมต่อ", "Connect"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { connectDialogNetwork = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val banner = wifiState.errorMessage ?: wifiState.statusMessage
        if (banner != null) {
            val isErr = wifiState.errorMessage != null
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (isErr && !wifiState.isWifiEnabled) {
                            onOpenSystemSettings()
                        } else {
                            onDismissBanner()
                        }
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (isErr) Color(0xFF7F1D1D) else Color(0xFF102A3D)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = banner,
                        color = if (isErr) Color.White else AccentCyan,
                        fontSize = 13.sp
                    )
                    if (isErr && !wifiState.isWifiEnabled) {
                        Text(
                            text = tr(
                                "แตะตรงนี้เพื่อเปิดหน้าตั้งค่า Wi-Fi ของรถทันที →",
                                "Tap here to open car System Wi-Fi Settings →"
                            ),
                            color = FavoriteGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Card 1: Wi-Fi status & quick toggle
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("สถานะ Wi-Fi ของจอรถ", "Car Head-Unit Wi-Fi Status"),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val statusText = when {
                            !wifiState.isWifiEnabled -> tr("ปิดอยู่", "Off")
                            wifiState.connectedSsid != null -> tr("เชื่อมต่อแล้ว: ${wifiState.connectedSsid}", "Connected: ${wifiState.connectedSsid}")
                            wifiState.isConnected -> tr("เชื่อมต่อ Wi-Fi แล้ว", "Wi-Fi Connected")
                            else -> tr("เปิดอยู่ (ยังไม่เชื่อมต่อเครือข่าย)", "On (Not connected)")
                        }
                        Text(
                            text = statusText,
                            color = if (wifiState.isWifiEnabled) AccentCyan else YouTubeRed,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        wifiState.ipAddress?.let { ip ->
                            Text("IP: $ip", color = TextSecondary, fontSize = 12.sp)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = tr("รีเฟรช", "Refresh"), tint = AccentCyan)
                        }
                        Switch(
                            checked = wifiState.isWifiEnabled,
                            onCheckedChange = { wantEnable ->
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !dhizukuReady) {
                                    onOpenSystemSettings()
                                } else {
                                    onToggleWifi(wantEnable)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentBlue
                            )
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenSystemSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = AccentCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("เปิดหน้าตั้งค่า Wi-Fi ของตัวรถ (System Wi-Fi)", "Open System Wi-Fi Settings"), color = AccentCyan, fontSize = 13.sp)
                }
            }
        }

        // Card 2: Auto-enable Wi-Fi on startup / boot
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("เปิด Wi-Fi อัตโนมัติเมื่อเปิดรถ / เปิดแอป", "Auto-Enable Wi-Fi on Car / App Start"),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "สั่งเปิด Wi-Fi ทันทีเมื่อสตาร์ทรถ / เปิดแอป ผ่าน Dhizuku (Device Owner) พร้อมกัน Wi-Fi หลับ",
                                "Automatically enables Wi-Fi on car start / app launch via Dhizuku (Device Owner) and keeps Wi-Fi awake."
                            ),
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = wifiState.autoEnableWifiOnStart,
                        onCheckedChange = onSetAutoEnableWifi,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AccentBlue
                        )
                    )
                }

                if (wifiState.autoEnableWifiOnStart) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "เปิดหน้าตั้งค่า Wi-Fi รถให้อัตโนมัติถ้าเปิดเองไม่ได้",
                                    "Auto-Open System Wi-Fi if Toggle Fails"
                                ),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr(
                                    "หากเฟิร์มแวร์รถบล็อกหรือยังไม่มีสิทธิ์ และ Wi-Fi ปิดอยู่ จะเด้งไปหน้ากดเปิด Wi-Fi ทันที",
                                    "If firmware blocks silent toggle while Wi-Fi is off, jumps straight to System Wi-Fi settings."
                                ),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = wifiState.autoPromptWifiIfStopped,
                            onCheckedChange = onSetAutoPromptWifiIfStopped,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentBlue
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("ต่อ Hotspot / Wi-Fi ประจำอัตโนมัติ", "Auto-Connect Preferred Hotspot / Wi-Fi"),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr(
                                    "หากยังไม่ต่อเน็ต ให้สั่งเชื่อมชื่อ Wi-Fi ด้านล่างอัตโนมัติ",
                                    "If offline, automatically connects to the saved SSID below."
                                ),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = wifiState.autoConnectPreferred,
                            onCheckedChange = onSetAutoConnectPreferred,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentBlue
                            )
                        )
                    }

                    if (wifiState.autoConnectPreferred) {
                        OutlinedTextField(
                            value = prefSsid,
                            onValueChange = { prefSsid = it },
                            label = { Text(tr("ชื่อ Hotspot / Wi-Fi (SSID)", "Hotspot / Wi-Fi Name (SSID)")) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = prefPass,
                            onValueChange = { prefPass = it },
                            label = { Text(tr("รหัสผ่าน (เว้นว่างถ้าเป็น Open)", "Password (leave blank if Open)")) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val sec = if (prefPass.isBlank()) "open" else "wpa2"
                                onSavePreferred(prefSsid, sec, prefPass)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(tr("บันทึก Wi-Fi ประจำ", "Save Preferred Wi-Fi"), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!isDirectOwner) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, FavoriteGold, RoundedCornerShape(10.dp)),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF33260B)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr(
                                    "สำคัญ: แอป Dhizuku ต้นฉบับไม่มีสิทธิ์ CHANGE_WIFI_STATE ในตัว จึงสั่งเปิด Wi-Fi ข้ามแอปไม่ได้\nวิธีแก้ถาวร (ทำครั้งเดียว ไม่ต้องใช้คอม): เปิดแอป Dhizuku -> แตะ \"Activation by Dhizuku\" -> เลือก JaecooMedia -> กด OK (โอนสิทธิ์ Device Owner ให้ JaecooMedia โดยตรง)",
                                    "Important: Stock Dhizuku lacks CHANGE_WIFI_STATE permission to toggle Wi-Fi across apps.\nPermanent fix (one-time, no PC needed): Open Dhizuku -> tap \"Activation by Dhizuku\" -> select JaecooMedia -> OK to transfer Device Owner directly."
                                ),
                                color = FavoriteGold,
                                fontSize = 12.sp
                            )
                            Button(
                                onClick = { onOpenDhizuku() },
                                colors = ButtonDefaults.buttonColors(containerColor = FavoriteGold)
                            ) {
                                Text(tr("เปิด Dhizuku เพื่อโอนสิทธิ์", "Open Dhizuku to Transfer Ownership"), color = Color(0xFF1F1600), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "พร้อมสมบูรณ์: JaecooMedia เป็น Device Owner โดยตรง มีสิทธิ์เปิด Wi-Fi อัตโนมัติหลัง Cold Boot แล้วครับ",
                            "Ready: JaecooMedia is direct Device Owner with permission to auto-enable Wi-Fi after cold boot."
                        ),
                        color = Color(0xFF22C55E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Card 3: Connect directly or Scan via Dhizuku
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("เชื่อมต่อ Hotspot / Wi-Fi โดยตรง", "Connect to Hotspot / Wi-Fi Directly"),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = manualSsid,
                    onValueChange = { manualSsid = it },
                    label = { Text(tr("ชื่อ Hotspot / Wi-Fi (SSID)", "Hotspot / Wi-Fi Name (SSID)")) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = manualPass,
                    onValueChange = { manualPass = it },
                    label = { Text(tr("รหัสผ่าน (เว้นว่างถ้าเป็น Open)", "Password (leave blank if Open)")) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val sec = if (manualPass.isBlank()) "open" else "wpa2"
                            onConnectWifi(manualSsid, sec, manualPass)
                        },
                        enabled = dhizukuReady && manualSsid.isNotBlank() && !wifiState.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("เชื่อมต่อเลย", "Connect Now"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onScanWifi,
                        enabled = dhizukuReady && !wifiState.isBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (wifiState.isBusy) tr("กำลังทำงาน...", "Working...") else tr("สแกน Wi-Fi", "Scan Wi-Fi"),
                            color = AccentCyan,
                            fontSize = 12.sp
                        )
                    }
                }

                if (!dhizukuReady) {
                    Text(
                        text = tr(
                            "ต้องอนุญาตสิทธิ์ Dhizuku ในแท็บ ซ่อน/ปิดแอป ก่อนจึงจะคุม Wi-Fi จากในแอปได้ (หรือกดปุ่มเปิด System Wi-Fi ด้านบนแทนได้ตลอด)",
                            "Grant Dhizuku permission in the Hide / Stop tab to manage Wi-Fi directly (or use Open System Wi-Fi above)."
                        ),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }

                wifiState.scanResults.forEach { net ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (net.isConnected) AccentCyan else BorderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                dialogPassword = if (net.ssid == wifiState.preferredSsid) wifiState.preferredPassword else ""
                                connectDialogNetwork = net
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceElevated
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Wifi,
                                contentDescription = null,
                                tint = if (net.isConnected) AccentCyan else TextSecondary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = net.ssid,
                                    color = if (net.isConnected) AccentCyan else TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${net.security.uppercase()} • ${net.rssi} dBm • ${net.frequencyMhz} MHz" +
                                        if (net.isConnected) tr(" • เชื่อมต่ออยู่", " • Connected") else "",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            if (net.security != "open") {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(110.dp))
    }
}

@Composable
private fun OtaUpdateSection(
    uiState: UpdaterUiState,
    dhizukuReady: Boolean,
    isDirectOwner: Boolean,
    onUrlChange: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadAndInstall: (onReadyToInstall: (File) -> Unit) -> Unit,
    onLaunchInstaller: (File) -> Unit,
    onSaveToDownloads: (File) -> Unit,
    onRefreshHomeLauncher: () -> Unit,
    onSetRefreshLauncherAfterUpdate: (Boolean) -> Unit,
    onRebootDevice: () -> Unit,
    onOpenDhizuku: () -> Unit,
    onRefreshDhizuku: () -> Unit
) {
    val context = LocalContext.current
    var showInstallPermissionDialog by remember { mutableStateOf(false) }
    var showRebootConfirmDialog by remember { mutableStateOf(false) }
    var pendingApkFile by remember { mutableStateOf<File?>(null) }

    fun handleInstallFile(file: File) {
        if (!dhizukuReady &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            pendingApkFile = file
            showInstallPermissionDialog = true
        } else {
            onLaunchInstaller(file)
        }
    }

    if (showRebootConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRebootConfirmDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(tr("รีสตาร์ทจอรถทันที?", "Reboot Head Unit Now?"), color = FavoriteGold, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    tr(
                        "จอรถ Jaecoo J5 จะรีบูตใหม่ 1 รอบเพื่อให้หน้า Home โหลดไอคอน JaecooMedia เวอร์ชันใหม่กลับมาแสดงตามปกติ",
                        "Your Jaecoo J5 head unit will reboot once so the Home launcher reloads the updated JaecooMedia icon."
                    ),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRebootConfirmDialog = false
                        onRebootDevice()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed)
                ) {
                    Text(tr("ยืนยันรีสตาร์ทจอรถ", "Confirm Reboot"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootConfirmDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    if (showInstallPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showInstallPermissionDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(tr("อนุญาตติดตั้งแอปอัปเดต", "Allow App Update Install"), color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    tr(
                        "กรุณาเปิดสิทธิ์ \"อนุญาตจากแหล่งนี้ (Allow from this source)\" ให้กับ JaecooMedia ก่อน จากนั้นกลับมากดติดตั้งได้เลยครับ",
                        "Please enable \"Allow from this source\" for JaecooMedia, then return and tap install."
                    ),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showInstallPermissionDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                ) {
                    Text(tr("ไปหน้าตั้งค่า", "Open Settings"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showInstallPermissionDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = tr("JaecooMedia เวอร์ชันปัจจุบัน", "Current JaecooMedia Version"),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (dhizukuReady) {
                    Text(
                        text = tr(
                            "Dhizuku (Device Owner) พร้อมใช้งาน: อัปเดตจาก GitHub จะติดตั้งเงียบให้อัตโนมัติและเปิดแอปกลับขึ้นมาเอง",
                            "Dhizuku (Device Owner) ready: GitHub updates install silently and relaunch automatically."
                        ),
                        color = Color(0xFF22C55E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (isDirectOwner) {
                        OutlinedButton(
                            onClick = { showRebootConfirmDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = FavoriteGold)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr(
                                    "รีสตาร์ทจอรถ (กรณีหน้า Home ยังไม่โชว์ไอคอน หลังจากที่ลง APP Version ใหม่)",
                                    "Reboot Head Unit (if Home icon missing after installing a new App version)"
                                ),
                                color = FavoriteGold,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, YouTubeRed, RoundedCornerShape(10.dp)),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF3B1518)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tr(
                                    "Dhizuku ยังไม่พร้อม/ไม่ได้อนุญาตสิทธิ์: แนะนำกดขอสิทธิ์ Dhizuku ในแท็บ ซ่อน/ปิดแอป ก่อน เพื่ออัปเดตเงียบผ่าน GitHub ได้ทันที",
                                    "Dhizuku not ready: grant Dhizuku permission in the Hide / Stop tab to enable silent OTA updates."
                                ),
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onOpenDhizuku,
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                                ) {
                                    Text(tr("เปิด Dhizuku", "Open Dhizuku"), color = Color.White, fontSize = 12.sp)
                                }
                                OutlinedButton(onClick = onRefreshDhizuku) {
                                    Text(tr("เช็กสถานะใหม่", "Re-check"), color = AccentCyan, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val candidates = listOf(
                            Intent().setClassName("com.android.settings", "com.android.settings.Settings\$SystemDashboardActivity"),
                            Intent("android.settings.SYSTEM_SETTINGS"),
                            Intent(Settings.ACTION_SETTINGS)
                        )
                        for (intent in candidates) {
                            val ok = runCatching {
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                                true
                            }.getOrDefault(false)
                            if (ok) break
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = AccentCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr(
                            "เปิดหน้า System ของรถ (System Settings)",
                            "Open Car System Settings"
                        ),
                        color = AccentCyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("ลิงก์สำหรับอัปเดตเวอร์ชันใหม่ (OTA)", "OTA Update Source URL"),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "ใส่ลิงก์ได้ 3 แบบ:\n1. ลิงก์ GitHub Repo หรือ Releases API\n2. ลิงก์ไฟล์ .apk โดยตรง\n3. ลิงก์ไฟล์ version.json",
                        "Supports 3 URL types:\n1. GitHub Repo or Releases API URL\n2. Direct .apk download link\n3. version.json link"
                    ),
                    color = TextSecondary,
                    fontSize = 13.sp
                )

                OutlinedTextField(
                    value = uiState.urlInput,
                    onValueChange = onUrlChange,
                    label = { Text(tr("URL ตรวจสอบอัปเดต / ลิงก์ APK", "Update Check / APK URL")) },
                    placeholder = { Text("https://github.com/pgbizarre/JaecooMedia") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceElevated,
                        unfocusedContainerColor = SurfaceElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = onCheckUpdate,
                    enabled = !uiState.isChecking && !uiState.isDownloading && uiState.urlInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (uiState.isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("กำลังตรวจสอบ...", "Checking..."), color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("ตรวจสอบ / เตรียมอัปเดต", "Check / Prepare Update"), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        uiState.errorMessage?.let { err ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF7F1D1D)
            ) {
                Text(
                    text = err,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        uiState.statusMessage?.let { msg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF102A3D)
            ) {
                Text(
                    text = msg,
                    color = AccentCyan,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        uiState.updateInfo?.let { info ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AccentCyan, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (info.isDirectApk) {
                            tr("พร้อมดาวน์โหลดและติดตั้ง", "Ready to Download & Install")
                        } else {
                            tr("เวอร์ชันบนเซิร์ฟเวอร์: ${info.versionName}", "Server Version: ${info.versionName}")
                        },
                        color = AccentCyan,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (info.changelog.isNotBlank()) {
                        Text(
                            text = info.changelog,
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    if (uiState.isDownloading) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { uiState.downloadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp),
                                color = AccentCyan,
                                trackColor = SurfaceElevated
                            )
                            Text(
                                text = tr("กำลังดาวน์โหลด... ${uiState.downloadProgress}%", "Downloading... ${uiState.downloadProgress}%"),
                                color = TextPrimary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                onDownloadAndInstall { downloadedFile ->
                                    handleInstallFile(downloadedFile)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color(0xFF031525)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("ดาวน์โหลดและติดตั้งอัปเดตทันที", "Download & Install Update Now"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    val apkToInstall = uiState.downloadedApk ?: pendingApkFile
                    if (apkToInstall != null && apkToInstall.exists() && !uiState.isDownloading) {
                        OutlinedButton(
                            onClick = { handleInstallFile(apkToInstall) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.InstallMobile, contentDescription = null, tint = AccentCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("กดติดตั้งไฟล์ที่โหลดไว้ซ้ำ", "Re-install Downloaded APK"), color = AccentCyan)
                        }
                        OutlinedButton(
                            onClick = { onSaveToDownloads(apkToInstall) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(tr("บันทึกไฟล์ไปโฟลเดอร์ Download", "Save APK to Download Folder"), color = TextSecondary)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(110.dp))
    }
}

@Composable
private fun ServiceCenterSection(
    serviceState: ServiceCenterUiState,
    webRemoteStatus: WebRemoteStatus,
    isDirectOwner: Boolean,
    onRefresh: () -> Unit,
    onCreateBackup: (Set<String>?) -> Unit,
    onPrepareForService: (ServiceCleanMode, Boolean, Set<String>?) -> Unit,
    onFactoryResetCar: (Boolean, Set<String>?) -> Unit,
    onRestoreHidden: () -> Unit,
    onRestoreFromLatest: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var autoBackupBeforeClean by remember { mutableStateOf(true) }
    var pendingConfirmMode by remember { mutableStateOf<ServiceCleanMode?>(null) }
    var showFactoryResetDialog by remember { mutableStateOf(false) }
    var showBackupPickerDialog by remember { mutableStateOf(false) }

    val allUserPkgs = remember(serviceState.userApps) {
        serviceState.userApps.map { it.packageName }.toSet()
    }
    var knownPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(allUserPkgs) {
        val newPkgs = allUserPkgs - knownPkgs
        selectedPackages = (selectedPackages intersect allUserPkgs) + newPkgs
        knownPkgs = allUserPkgs
    }

    val primaryUrl = webRemoteStatus.urls.firstOrNull()
    val qrBitmap = remember(primaryUrl) {
        primaryUrl?.let { QrCodeHelper.generateQrBitmap(it, 360)?.asImageBitmap() }
    }

    if (showBackupPickerDialog) {
        AlertDialog(
            onDismissRequest = { showBackupPickerDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(
                    text = tr(
                        "เลือกแอปที่ต้องการสำรอง (${selectedPackages.size}/${serviceState.userApps.size})",
                        "Select Apps to Back Up (${selectedPackages.size}/${serviceState.userApps.size})"
                    ),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { selectedPackages = allUserPkgs },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr("เลือกทั้งหมด", "Select All"), color = AccentCyan, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { selectedPackages = emptySet() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr("ไม่เลือกแอป", "Clear All"), color = TextSecondary, fontSize = 12.sp)
                        }
                    }

                    if (serviceState.userApps.isEmpty()) {
                        Text(
                            text = tr(
                                "ไม่มีแอปเสริม (ระบบจะสำรองเฉพาะตั้งค่า M3U/วิทยุ/YouTube ของ JaecooMedia)",
                                "No extra apps found (will back up JaecooMedia M3U/Radio/YouTube settings only)"
                            ),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            serviceState.userApps.forEach { entry ->
                                val checked = selectedPackages.contains(entry.packageName)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (checked) Color(0xFF102A3D) else SurfaceElevated)
                                        .clickable {
                                            selectedPackages = if (checked) {
                                                selectedPackages - entry.packageName
                                            } else {
                                                selectedPackages + entry.packageName
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            selectedPackages = if (isChecked) {
                                                selectedPackages + entry.packageName
                                            } else {
                                                selectedPackages - entry.packageName
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = AccentCyan,
                                            checkmarkColor = Color(0xFF031525)
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label + if (entry.isHidden) tr(" (ซ่อนอยู่)", " (Hidden)") else "",
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.packageName} • ${String.format(java.util.Locale.US, "%.1f MB", entry.sizeMb)}",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackupPickerDialog = false
                        onCreateBackup(selectedPackages)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                ) {
                    Text(
                        text = tr("เริ่มสำรอง (${selectedPackages.size} แอป)", "Start Backup (${selectedPackages.size} apps)"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupPickerDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    pendingConfirmMode?.let { confirmMode ->
        AlertDialog(
            onDismissRequest = { pendingConfirmMode = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    text = if (confirmMode == ServiceCleanMode.UNINSTALL_USER_APPS) {
                        tr("ยืนยันลบแอปที่เลือกก่อนเข้าศูนย์?", "Uninstall Selected Apps Before Service?")
                    } else {
                        tr("ยืนยันซ่อนแอปที่เลือกชั่วคราว?", "Temporarily Hide Selected Apps?")
                    },
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (confirmMode == ServiceCleanMode.UNINSTALL_USER_APPS) {
                        tr(
                            "ระบบจะถอนการติดตั้งแอปที่เลือกไว้ (${selectedPackages.size}/${serviceState.userApps.size} แอป) ยกเว้น JaecooMedia และแอประบบ" +
                                if (autoBackupBeforeClean) "\n\n(เปิดสำรองไฟล์ .zip ของแอปที่เลือกก่อนลบให้อัตโนมัติแล้ว)" else "",
                            "Will uninstall selected apps (${selectedPackages.size}/${serviceState.userApps.size}) except JaecooMedia and system apps." +
                                if (autoBackupBeforeClean) "\n\n(Auto-backup .zip enabled before uninstalling)" else ""
                        )
                    } else {
                        tr(
                            "ระบบจะซ่อนแอปที่เลือกไว้ (${selectedPackages.size}/${serviceState.userApps.size} แอป) จากหน้า Home โดยข้อมูลล็อกอินภายในแอปจะยังคงอยู่ครบ เมื่อกลับจากศูนย์กดคืนค่าได้ทันที",
                            "Will hide selected apps (${selectedPackages.size}/${serviceState.userApps.size}) from Home while keeping app logins & data intact. Restore anytime after service."
                        )
                    },
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmMode = null
                        onPrepareForService(confirmMode, autoBackupBeforeClean, selectedPackages)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (confirmMode == ServiceCleanMode.UNINSTALL_USER_APPS) YouTubeRed else AccentCyan,
                        contentColor = if (confirmMode == ServiceCleanMode.UNINSTALL_USER_APPS) Color.White else Color(0xFF031525)
                    )
                ) {
                    Text(tr("ยืนยันดำเนินการ", "Confirm"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmMode = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    if (showFactoryResetDialog) {
        AlertDialog(
            onDismissRequest = { showFactoryResetDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(
                    text = tr("ยืนยันคืนค่ารถกลับเป็นสภาพเดิม?", "Restore Vehicle to 100% Stock?"),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = tr(
                        "ระบบจะดำเนินการตามลำดับดังนี้:\n" +
                            "1. สำรองแอปที่เลือก + ตั้งค่าเป็นไฟล์ .zip เก็บไว้ในโฟลเดอร์ Download (ไม่หายเมื่อลบแอป)\n" +
                            "2. เปิดแสดงแอปที่เคยซ่อนไว้ทั้งหมด (รวมถึงแอประบบเดิม)\n" +
                            "3. ลบแอปเสริมที่เลือกไว้ทั้งหมด + ลบ Dhizuku\n" +
                            "4. ล้างสิทธิ์ Device Owner และเปิดหน้าต่างให้กดลบ JaecooMedia เพื่อกลับเป็นรถเดิมจากโรงงาน\n\n" +
                            "(แนะนำโหลดไฟล์ .zip เก็บไว้ในคอมพ์ด้วยก่อนกดครับ)",
                        "Steps to be performed:\n" +
                            "1. Back up selected apps + settings as a .zip in Download (safe even after uninstall)\n" +
                            "2. Unhide all previously hidden apps (including stock system apps)\n" +
                            "3. Uninstall selected extra apps + remove Dhizuku\n" +
                            "4. Clear Device Owner & prompt to uninstall JaecooMedia for 100% factory stock\n\n" +
                            "(Recommended: download the .zip to your computer first)"
                    ),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFactoryResetDialog = false
                        onFactoryResetCar(autoBackupBeforeClean, selectedPackages)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed, contentColor = Color.White)
                ) {
                    Text(tr("ยืนยันคืนรถเดิม", "Confirm Factory Restore"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFactoryResetDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (serviceState.isBusy && !serviceState.progressText.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AccentCyan, RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF102A3D)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AccentCyan, strokeWidth = 2.5.dp)
                    Text(serviceState.progressText, color = AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        serviceState.statusMessage?.let { msg ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismissBanner),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0E3A24)
            ) {
                Text(msg, color = Color(0xFF86EFAC), fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
        }

        serviceState.errorMessage?.let { err ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismissBanner),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF7F1D1D)
            ) {
                Text(err, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            }
        }

        // Card 1: Control from PC/iPhone via QR Code & IP
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("สแกน QR Code / เข้าผ่าน IP บนคอมพิวเตอร์", "Scan QR Code / Open IP on Computer"),
                        color = AccentCyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onRefresh, enabled = !serviceState.isBusy) {
                        Icon(Icons.Default.Refresh, contentDescription = tr("รีเฟรช", "Refresh"), tint = AccentCyan)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (webRemoteStatus.isRunning && qrBitmap != null && primaryUrl != null) {
                        Box(
                            modifier = Modifier
                                .size(148.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR Code หน้าเข้าศูนย์",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = primaryUrl ?: tr("กรุณาต่อ Wi-Fi และเปิดรีโมตมือถือก่อน", "Connect Wi-Fi and start Mobile Web Remote first"),
                            color = AccentCyan,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "สแกน QR Code ด้วยมือถือ หรือพิมพ์ IP ด้านบนในเบราว์เซอร์คอมพิวเตอร์ (Wi-Fi วงเดียวกัน) แล้วเข้าแท็บ \"🔧 เข้าศูนย์\" เพื่อเลือกแอป ดาวน์โหลด .zip เก็บลงคอมพ์ หรืออัปโหลดคืนค่าได้เลย",
                                "Scan QR on phone or open IP in your PC browser (same Wi-Fi), then open the Service tab to download or restore .zip backups."
                            ),
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = if (isDirectOwner) {
                                tr("✓ JaecooMedia เป็น Device Owner โดยตรง: ลบและติดตั้งคืนอัตโนมัติได้ทุกแอป", "✓ Direct Device Owner active: silent uninstall & restore ready")
                            } else {
                                tr("⚠ ยังไม่ได้เป็น Device Owner โดยตรง: แนะนำใช้โหมด \"ซ่อนแอปทั้งหมด\"", "⚠ Not direct Device Owner: \"Hide Selected Apps\" mode recommended")
                            },
                            color = if (isDirectOwner) Color(0xFF22C55E) else FavoriteGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Card 2: Step 1 Backup (with app picker dialog)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("ขั้นตอนที่ 1: เลือกแอปและสำรองข้อมูล (.zip)", "Step 1: Select Apps & Backup (.zip)"),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "เลือกไว้ ${selectedPackages.size}/${serviceState.userApps.size} แอป (ค่าเริ่มต้นเลือกทั้งหมด) • แอปที่ซ่อนอยู่ ${serviceState.hiddenAppsCount} แอป\n(สำรองไฟล์ APK ตัวติดตั้งของแอปที่เลือก + ข้อมูล M3U, Radio, YouTube, Wi-Fi และตั้งค่าของ JaecooMedia ลงไฟล์ .zip และเซฟลง Download)",
                        "Selected ${selectedPackages.size}/${serviceState.userApps.size} apps • ${serviceState.hiddenAppsCount} hidden\n(Backs up selected APKs + JaecooMedia M3U, Radio, YouTube, Wi-Fi & prefs to Download as .zip)"
                    ),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                if (!serviceState.latestBackupName.isNullOrBlank()) {
                    val sizeMb = String.format(java.util.Locale.US, "%.1f MB", serviceState.latestBackupSizeBytes / (1024.0 * 1024.0))
                    Text(
                        text = tr(
                            "ไฟล์สำรองล่าสุดบนเครื่อง: ${serviceState.latestBackupName} (${serviceState.latestBackupAppCount} แอป • $sizeMb)",
                            "Latest local backup: ${serviceState.latestBackupName} (${serviceState.latestBackupAppCount} apps • $sizeMb)"
                        ),
                        color = Color(0xFF22C55E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Button(
                    onClick = { showBackupPickerDialog = true },
                    enabled = !serviceState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr(
                            "เลือกแอปที่จะสำรองและสร้างไฟล์ .zip (${selectedPackages.size} แอป)",
                            "Select Apps & Create Backup .zip (${selectedPackages.size} apps)"
                        ),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Card 3: Step 2 Prepare for Service Center
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr(
                        "ขั้นตอนที่ 2: เตรียมรถเข้าศูนย์ (ตามแอปที่เลือกไว้ ${selectedPackages.size} แอป)",
                        "Step 2: Prepare Car for Service (${selectedPackages.size} apps)"
                    ),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr("สำรองไฟล์ .zip ให้อัตโนมัติก่อนลบ/ซ่อน", "Auto-backup .zip before hiding/uninstalling"),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoBackupBeforeClean,
                        onCheckedChange = { autoBackupBeforeClean = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentCyan)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { pendingConfirmMode = ServiceCleanMode.HIDE_USER_APPS },
                        enabled = !serviceState.isBusy && selectedPackages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("ซ่อนที่เลือก (${selectedPackages.size})", "Hide Selected (${selectedPackages.size})"), color = AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { pendingConfirmMode = ServiceCleanMode.UNINSTALL_USER_APPS },
                        enabled = !serviceState.isBusy && isDirectOwner && selectedPackages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7F1D1D)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("ลบที่เลือก (${selectedPackages.size})", "Uninstall (${selectedPackages.size})"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = { showFactoryResetDialog = true },
                    enabled = !serviceState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, tint = YouTubeRed, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("คืนรถเดิม 100% (ลบทุกแอป + JaecooMedia + Dhizuku)", "Restore 100% Factory Stock (Remove Apps + Media + Dhizuku)"),
                        color = YouTubeRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Card 4: Step 3 Restore
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("ขั้นตอนที่ 3: คืนค่ากลับเหมือนเดิมหลังกลับจากศูนย์", "Step 3: Restore After Service"),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRestoreHidden,
                        enabled = !serviceState.isBusy && (serviceState.serviceHiddenCount > 0 || serviceState.hiddenAppsCount > 0),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("เลิกซ่อนแอปที่ซ่อนไว้", "Unhide Hidden Apps"), color = Color(0xFF22C55E), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onRestoreFromLatest,
                        enabled = !serviceState.isBusy && !serviceState.latestBackupName.isNullOrBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = Color(0xFF031525)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("ติดตั้งคืนจากไฟล์ล่าสุด", "Restore from Latest .zip"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = tr(
                        "• หมายเหตุ: Android ไม่อนุญาตให้สำรองรหัสผ่าน/ข้อมูลภายในของแอปอื่น หากใช้โหมด \"ลบแอป\" หลังคืนค่าจะต้องล็อกอินในแอปอื่นใหม่ (ส่วน M3U, วิทยุ, YouTube ใน JaecooMedia กลับมาครบ 100%)",
                        "• Note: Android blocks third-party app passwords/private data. Uninstalled apps will need re-login after restore, while JaecooMedia M3U/Radio/YouTube restore 100%."
                    ),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        if (serviceState.userApps.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = SurfaceDark
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tr(
                                "เลือกแอปเสริม (${selectedPackages.size}/${serviceState.userApps.size})",
                                "Select Extra Apps (${selectedPackages.size}/${serviceState.userApps.size})"
                            ),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selectedPackages = allUserPkgs }) {
                            Text(tr("เลือกทั้งหมด", "Select All"), color = AccentCyan, fontSize = 12.sp)
                        }
                        TextButton(onClick = { selectedPackages = emptySet() }) {
                            Text(tr("ล้างทั้งหมด", "Clear All"), color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                    serviceState.userApps.forEach { entry ->
                        val checked = selectedPackages.contains(entry.packageName)
                        val rowBg = when {
                            entry.isCoreApp && checked -> Color(0x38F43F5E)
                            entry.isCoreApp -> Color(0x1EF43F5E)
                            checked -> Color(0xFF102A3D)
                            else -> SurfaceElevated
                        }
                        val rowBorder = if (entry.isCoreApp) Color(0x80F43F5E) else Color.Transparent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(rowBg)
                                .border(if (entry.isCoreApp) 1.dp else 0.dp, rowBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedPackages = if (checked) {
                                        selectedPackages - entry.packageName
                                    } else {
                                        selectedPackages + entry.packageName
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedPackages = if (isChecked) {
                                        selectedPackages + entry.packageName
                                    } else {
                                        selectedPackages - entry.packageName
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = if (entry.isCoreApp) Color(0xFFF43F5E) else AccentCyan,
                                    checkmarkColor = Color.White
                                )
                            )
                            Text(
                                text = "${entry.label}${if (entry.isCoreApp) tr(" (แอปหลัก)", " (Core App)") else ""}${if (entry.isHidden) tr(" (ซ่อนอยู่)", " (Hidden)") else ""}",
                                color = if (entry.isCoreApp) Color(0xFFFCA5A5) else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (entry.isCoreApp) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f MB", entry.sizeMb),
                                color = if (entry.isCoreApp) Color(0xFFFDA4AF) else AccentCyan,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(110.dp))
    }
}

private val CoffeeGold = Color(0xFFFFDD00)
private val CoffeeGoldSoft = Color(0xFFFDE68A)
private val CoffeeEspresso = Color(0xFF1F1400)

@Composable
private fun LanguageTogglePill() {
    val context = LocalContext.current
    val currentLang = LocalAppLang.current
    val isEn = currentLang == AppLang.EN
    Surface(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = 1.5.dp,
                color = AccentCyan,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { AppLangManager.toggle(context) },
        color = SurfaceElevated
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isEn) "🌐 TH / EN" else "🌐 TH / EN",
                color = AccentCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(5.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AccentCyan
            ) {
                Text(
                    text = currentLang.label,
                    color = Color(0xFF031525),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun BuyMeCoffeeTabPill(
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                color = if (selected) Color.White else CoffeeGold,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) CoffeeGold else Color(0xFF3A2900)
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.LocalCafe,
                contentDescription = null,
                tint = if (selected) CoffeeEspresso else CoffeeGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Buy Me a Coffee",
                color = if (selected) CoffeeEspresso else CoffeeGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BuyMeCoffeeSection() {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val currentLang = LocalAppLang.current
    val kofiUrl = "https://ko-fi.com/jaecoomedia"
    val kofiQrBitmap = remember {
        QrCodeHelper.generateQrBitmap(kofiUrl, 420)?.asImageBitmap()
    }
    var payMode by remember { mutableStateOf(if (currentLang == AppLang.EN) "kofi" else "promptpay") }
    var copiedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(currentLang) {
        payMode = if (currentLang == AppLang.EN) "kofi" else "promptpay"
    }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            kotlinx.coroutines.delay(2500L)
            copiedNotice = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Banner Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF422C00), Color(0xFF231806), Color(0xFF382400))
                    )
                )
                .border(1.5.dp, CoffeeGold, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(CoffeeGold),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalCafe,
                        contentDescription = null,
                        tint = CoffeeEspresso,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Buy Me a Coffee",
                            color = CoffeeGold,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFB7185),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = tr("เลี้ยงกาแฟสนับสนุนผู้พัฒนา JaecooMedia", "Buy the JaecooMedia developer a coffee"),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "หากถูกใจ YouTube ไร้โฆษณา, TV/Radio, รีโมตมือถือ และโหมดเข้าศูนย์ สามารถสแกน PromptPay หรือ Ko-fi ด้านล่างเป็นกำลังใจได้ครับ",
                            "Enjoying ad-free YouTube, TV/Radio, Mobile Web Remote & Service mode? Support via Ko-fi or PromptPay QR below."
                        ),
                        color = CoffeeGoldSoft,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Method Switcher: PromptPay (TH) vs Ko-fi (Card / Global)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceDark)
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "promptpay" to tr("🇹🇭 PromptPay QR (ธนาคารไทย)", "🇹🇭 PromptPay (Thai Bank)"),
                "kofi" to tr("☕ Ko-fi (บัตรเครดิต / ต่างชาติ)", "☕ Ko-fi (Card / Apple Pay)")
            ).forEach { (key, label) ->
                val selected = payMode == key
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { payMode = key },
                    color = if (selected) CoffeeGold else Color.Transparent
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                            text = label,
                            color = if (selected) CoffeeEspresso else TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // QR Code Card (Switches cleanly between PromptPay and Ko-fi)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, CoffeeGold, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = SurfaceDark
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (payMode == "promptpay") {
                    Text(
                        text = tr("PromptPay QR • สแกนผ่านแอปธนาคารได้เลย", "PromptPay QR • Scan with Thai Banking App"),
                        color = CoffeeGold,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        modifier = Modifier.border(3.dp, CoffeeGold, RoundedCornerShape(16.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.qr_promptpay),
                            contentDescription = "PromptPay QR Code",
                            modifier = Modifier
                                .size(220.dp)
                                .padding(12.dp)
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp)),
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceElevated
                    ) {
                        Text(
                            text = tr(
                                "สแกน QR PromptPay ด้วยแอปธนาคารบนมือถือ เพื่อเลี้ยงกาแฟผู้พัฒนา",
                                "Scan this PromptPay QR with your banking app to support the developer."
                            ),
                            color = CoffeeGoldSoft,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                } else {
                    Text(
                        text = tr("Ko-fi QR • สแกนด้วยกล้องมือถือ (บัตร / Apple Pay)", "Ko-fi QR • Scan to Pay with Card / Apple Pay"),
                        color = CoffeeGold,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        modifier = Modifier.border(3.dp, CoffeeGold, RoundedCornerShape(16.dp))
                    ) {
                        if (kofiQrBitmap != null) {
                            Image(
                                bitmap = kofiQrBitmap,
                                contentDescription = "Ko-fi QR Code",
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(12.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCode2,
                                    contentDescription = "Ko-fi",
                                    tint = CoffeeEspresso,
                                    modifier = Modifier.size(96.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp)),
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceElevated
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = kofiUrl,
                                color = AccentCyan,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = tr(
                                    "สแกน QR ด้วยมือถือ รองรับ Visa / Mastercard / Apple Pay / Google Pay (กำหนดยอดเองได้)",
                                    "Scan QR with your phone — supports Visa, Mastercard, Apple Pay & Google Pay (any amount)"
                                ),
                                color = CoffeeGoldSoft,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(kofiUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CoffeeGold,
                                contentColor = CoffeeEspresso
                            ),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("เปิดหน้า Ko-fi", "Open Ko-fi"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(kofiUrl))
                                copiedNotice = true
                            },
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (copiedNotice) tr("✓ คัดลอกแล้ว", "✓ Copied!") else tr("คัดลอกลิงก์", "Copy Link"),
                                color = AccentCyan,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = tr(
                "JaecooMedia v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • ขอบคุณทุกการสนับสนุนครับ",
                "JaecooMedia v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Thank you for your support!"
            ),
            color = TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(110.dp))
    }
}
