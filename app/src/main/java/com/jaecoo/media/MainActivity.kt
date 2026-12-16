package com.jaecoo.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.data.InstallEventBus
import com.jaecoo.media.data.InstallSessionEvent
import com.jaecoo.media.data.OtaPostUpdateHelper
import com.jaecoo.media.data.PlayerDisplayMode
import com.jaecoo.media.i18n.AppLangManager
import com.jaecoo.media.i18n.LocalAppLang
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.player.PopupPlayerService
import com.jaecoo.media.ui.MainTab
import com.jaecoo.media.ui.MainViewModel
import com.jaecoo.media.ui.components.VideoPlayerSection
import com.jaecoo.media.ui.screens.M3uScreen
import com.jaecoo.media.ui.screens.PremiumScreen
import com.jaecoo.media.ui.screens.RadioScreen
import com.jaecoo.media.ui.screens.UpdateScreen
import com.jaecoo.media.ui.screens.WebRemoteSection
import com.jaecoo.media.ui.screens.YouTubeScreen
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BgDark
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.JaecooMediaTheme
import com.jaecoo.media.ui.theme.LocalBaseDensity
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary
import com.jaecoo.media.ui.theme.YouTubeRed

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val initialPostUpdate = OtaPostUpdateHelper.consumeShouldOpenOtaTab(this, intent)
        AppLangManager.init(this)

        setContent {
            val appLang by AppLangManager.lang.collectAsState()
            CompositionLocalProvider(LocalAppLang provides appLang) {
                JaecooMediaTheme {
                    JaecooMediaRoot(
                        viewModel = viewModel,
                        initialPostUpdate = initialPostUpdate,
                        onRequestPopup = { startPopupOrAskPermission() },
                        onReturnFromPopup = { PopupPlayerService.stop(this) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PopupPlayerService.stop(this)
        if (OtaPostUpdateHelper.consumeShouldOpenOtaTab(this, intent)) {
            viewModel.handleInitialAppLaunch(fromPostUpdate = true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.selectedTab.value == MainTab.UPDATE) {
            viewModel.refreshDhizukuAndApps()
            viewModel.refreshWifiStatus()
        }
    }

    private fun startPopupOrAskPermission(): Boolean {
        return if (Settings.canDrawOverlays(this)) {
            PopupPlayerService.start(this)
            true
        } else {
            false
        }
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }
}

@Composable
private fun MainActivity.JaecooMediaRoot(
    viewModel: MainViewModel,
    initialPostUpdate: Boolean,
    onRequestPopup: () -> Boolean,
    onReturnFromPopup: () -> Unit
) {
    val selectedTab by viewModel.selectedTab.collectAsState()
    val selectedSettingsSubTab by viewModel.settingsSubTab.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val m3uUi by viewModel.m3uUi.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val openedProfile by viewModel.openedProfile.collectAsState()
    val ytUi by viewModel.ytUi.collectAsState()
    val googleAccountState by viewModel.googleAccountState.collectAsState()
    val updaterUi by viewModel.updaterUi.collectAsState()
    val dhizukuStatus by viewModel.dhizukuStatus.collectAsState()
    val isDirectOwner by viewModel.isDirectOwner.collectAsState()
    val hasUsageAccess by viewModel.hasUsageAccess.collectAsState()
    val wifiUiState by viewModel.wifiUiState.collectAsState()
    val serviceCenterUi by viewModel.serviceCenterUi.collectAsState()
    val appManagerUi by viewModel.appManagerUi.collectAsState()
    val managedApps by viewModel.filteredManagedApps.collectAsState()
    val webRemoteStatus by viewModel.webRemoteStatus.collectAsState()
    val premiumUiState by viewModel.premiumUiState.collectAsState()
    val channels by viewModel.filteredChannels.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val radioUi by viewModel.radioUi.collectAsState()
    val radioStations by viewModel.filteredRadioStations.collectAsState()
    val radioCategories by viewModel.radioCategories.collectAsState()
    val offlineVideos by viewModel.offlineVideos.collectAsState()
    val offlineDownloads by viewModel.offlineDownloads.collectAsState()
    val offlineStorageInfo by viewModel.offlineStorageInfo.collectAsState()
    val watchProgressMap by viewModel.watchProgressMap.collectAsState()

    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    var showRemoteDialog by remember { mutableStateOf(false) }
    var playerDisplayMode by remember { mutableStateOf(PlayerDisplayMode.NORMAL) }
    var autoMinimizedForSearch by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun restorePlayerIfAutoMinimized() {
        if (autoMinimizedForSearch) {
            autoMinimizedForSearch = false
            if (playerDisplayMode == PlayerDisplayMode.MINI) {
                playerDisplayMode = PlayerDisplayMode.NORMAL
            }
        }
    }

    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible && autoMinimizedForSearch) {
            restorePlayerIfAutoMinimized()
            focusManager.clearFocus()
        }
        wasImeVisible = imeVisible
    }

    LaunchedEffect(Unit) {
        viewModel.handleInitialAppLaunch(fromPostUpdate = initialPostUpdate)
        InstallEventBus.events.collect { event ->
            if (event is InstallSessionEvent.NeedUserConfirm) {
                runCatching {
                    val launchIntent = Intent(event.confirmIntent).apply {
                        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(launchIntent)
                }.onFailure { err ->
                    viewModel.reportInstallError(
                        AppLangManager.pick(
                            "จอรถไม่มีหน้าต่างติดตั้ง APK (${err.javaClass.simpleName}) กรุณาอนุญาตสิทธิ์ Dhizuku ก่อนแล้วกดติดตั้งใหม่ หรือใช้ไฟล์จาก Download / adb install",
                            "Head unit lacks APK installer UI (${err.javaClass.simpleName}). Please grant Dhizuku permission and retry, or install via Download / adb install."
                        )
                    )
                }
            }
        }
    }

    LaunchedEffect(wifiUiState.shouldPromptSystemWifi) {
        if (wifiUiState.shouldPromptSystemWifi) {
            viewModel.consumeWifiPromptFlag()
            viewModel.openSystemWifiSettings()
        }
    }

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(tr("อนุญาตแสดงหน้าต่างลอย (Overlay)", "Allow Floating Window (Overlay)"), color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    tr(
                        "เพื่อให้วิดีโอลอยทับหน้าหลักหรือแผนที่บนจอ Jaecoo J5 ได้ กรุณาเปิดสิทธิ์ \"แสดงทับแอปอื่น (Display over other apps)\" ให้กับ JaecooMedia ก่อนครับ",
                        "To float video over the home screen or maps on your Jaecoo J5, please grant \"Display over other apps\" permission to JaecooMedia."
                    ),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayPermissionDialog = false
                        openOverlayPermissionSettings()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                ) {
                    Text(tr("ไปหน้าตั้งค่า", "Open Settings"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    if (showRemoteDialog) {
        Dialog(
            onDismissRequest = { showRemoteDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.84f)
                    .border(1.dp, AccentCyan, RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = BgDark
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Remote Control from Mobile (via IP Address)",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showRemoteDialog = false }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = tr("ปิด", "Close"),
                                tint = TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        WebRemoteSection(
                            status = webRemoteStatus,
                            onToggle = viewModel::toggleWebRemote,
                            onRefresh = viewModel::refreshWebRemote
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
    ) {
        // TOP TAB BAR (Always visible above Jaecoo J5 bottom climate bar!)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceDark
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopNavTabButton(
                    label = "TV / M3U",
                    icon = Icons.Default.LiveTv,
                    selected = selectedTab == MainTab.M3U,
                    accentColor = AccentCyan,
                    onClick = { viewModel.selectTab(MainTab.M3U) },
                    modifier = Modifier.weight(1f)
                )
                TopNavTabButton(
                    label = "YouTube",
                    icon = Icons.Default.PlayCircle,
                    selected = selectedTab == MainTab.YOUTUBE,
                    accentColor = YouTubeRed,
                    onClick = { viewModel.selectTab(MainTab.YOUTUBE) },
                    modifier = Modifier.weight(1f)
                )
                TopNavTabButton(
                    label = "Radio",
                    icon = Icons.Default.Radio,
                    selected = selectedTab == MainTab.RADIO,
                    accentColor = Color(0xFF22C55E),
                    onClick = { viewModel.selectTab(MainTab.RADIO) },
                    modifier = Modifier.weight(1f)
                )
                TopNavTabButton(
                    label = "Premium",
                    icon = Icons.Default.WorkspacePremium,
                    selected = selectedTab == MainTab.PREMIUM,
                    accentColor = FavoriteGold,
                    onClick = { viewModel.selectTab(MainTab.PREMIUM) },
                    modifier = Modifier.weight(1f)
                )
                TopRemoteIconButton(
                    active = webRemoteStatus.isRunning,
                    selected = showRemoteDialog,
                    onClick = {
                        viewModel.refreshWebRemote()
                        showRemoteDialog = true
                    }
                )
                TopUpdateIconButton(
                    selected = selectedTab == MainTab.UPDATE,
                    onClick = {
                        viewModel.selectTab(
                            if (selectedTab == MainTab.UPDATE) MainTab.M3U else MainTab.UPDATE
                        )
                    }
                )
            }
        }

        // Shared Single Media3 Player Section (stops M3U <-> YouTube seamlessly)
        val activeYtForDownload = playerState.activeMedia as? ActiveMedia.YouTube
        val activeYtKey = activeYtForDownload?.video?.url?.let { u ->
            Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(u)?.groupValues?.get(1)
                ?: Regex("""(?:youtu\.be|shorts|live|embed)/([A-Za-z0-9_-]{11})""").find(u)?.groupValues?.get(1)
                ?: u.hashCode().toUInt().toString(16)
        }
        VideoPlayerSection(
            player = viewModel.playerManager.player,
            playerState = playerState,
            displayMode = playerDisplayMode,
            onChangeDisplayMode = { mode ->
                autoMinimizedForSearch = false
                playerDisplayMode = mode
            },
            onTogglePlayPause = { viewModel.playerManager.togglePlayPause() },
            onSeekRelative = { delta -> viewModel.playerManager.seekRelative(delta) },
            onSelectSpeed = { speed -> viewModel.playerManager.setPlaybackSpeed(speed) },
            onStop = {
                autoMinimizedForSearch = false
                playerDisplayMode = PlayerDisplayMode.NORMAL
                onReturnFromPopup()
                viewModel.playerManager.stopAndClear()
            },
            onOpenPopup = {
                if (!onRequestPopup()) {
                    showOverlayPermissionDialog = true
                }
            },
            onReturnFromPopup = onReturnFromPopup,
            onSelectQuality = { idx -> viewModel.playerManager.selectYouTubeQuality(idx) },
            onSelectAudioTrack = { idx -> viewModel.playerManager.selectYouTubeAudioTrack(idx) },
            onSkipPrevious = viewModel::playPreviousYouTubeVideo,
            onSkipNext = viewModel::playNextYouTubeVideo,
            isOfflineDownloaded = activeYtKey != null && offlineVideos.any { it.videoId == activeYtKey },
            offlineDownloadProgress = activeYtKey?.let { offlineDownloads[it] },
            onDownloadOffline = {
                activeYtForDownload?.video?.let { viewModel.downloadVideoForOffline(it) }
            },
            onCancelOfflineDownload = viewModel::cancelOfflineDownload
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (selectedTab) {
                MainTab.M3U -> {
                    val playingM3uUrl = (playerState.activeMedia as? ActiveMedia.M3u)?.channel?.url
                    M3uScreen(
                        uiState = m3uUi,
                        profiles = profiles,
                        openedProfile = openedProfile,
                        channels = channels,
                        categories = categories,
                        playingChannelUrl = playingM3uUrl,
                        onOpenProfile = viewModel::openProfile,
                        onCloseProfile = viewModel::closeProfile,
                        onAddUrlProfile = viewModel::addUrlProfile,
                        onUpdateProfile = viewModel::updateProfile,
                        onRefreshProfile = viewModel::refreshProfile,
                        onDeleteProfile = viewModel::deleteProfile,
                        onImportUri = viewModel::importM3uUri,
                        onImportLocalFile = viewModel::importLocalFile,
                        onScanLocalFiles = viewModel::scanLocalM3uFiles,
                        onLoadDemo = viewModel::loadDemoProfile,
                        onSearchChange = viewModel::updateM3uSearch,
                        onSelectCategory = viewModel::selectM3uCategory,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onPlayChannel = viewModel::playM3uChannel,
                        onToggleLayoutMode = viewModel::toggleM3uLayoutMode,
                        onDismissBanner = viewModel::dismissM3uBanner,
                        onShowError = viewModel::showM3uError
                    )
                }
                MainTab.YOUTUBE -> {
                    val activeYt = playerState.activeMedia as? ActiveMedia.YouTube
                    YouTubeScreen(
                        uiState = ytUi,
                        accountState = googleAccountState,
                        playingVideoUrl = activeYt?.video?.url,
                        playingChannelName = activeYt?.video?.channelName,
                        onQueryChange = viewModel::updateYouTubeQuery,
                        onSearch = { customQuery ->
                            restorePlayerIfAutoMinimized()
                            viewModel.searchYouTube(customQuery)
                        },
                        onSearchFocusChanged = { focused ->
                            if (focused &&
                                playerState.activeMedia != null &&
                                !playerState.isPopupActive &&
                                playerDisplayMode == PlayerDisplayMode.NORMAL
                            ) {
                                autoMinimizedForSearch = true
                                playerDisplayMode = PlayerDisplayMode.MINI
                            }
                        },
                        onSelectFeedTab = { tab ->
                            focusManager.clearFocus()
                            restorePlayerIfAutoMinimized()
                            viewModel.selectYouTubeFeedTab(tab)
                        },
                        onSelectSubCategory = { tab, sub ->
                            focusManager.clearFocus()
                            restorePlayerIfAutoMinimized()
                            viewModel.selectYouTubeSubCategory(tab, sub)
                        },
                        onSelectPage = viewModel::selectYouTubePage,
                        onNextPage = viewModel::loadNextYouTubePage,
                        onDeleteSearchHistory = viewModel::deleteSearchHistoryItem,
                        onClearSearchHistory = viewModel::clearSearchHistory,
                        onOpenChannel = viewModel::openYouTubeChannel,
                        onBackToChannels = viewModel::closeYouTubeChannel,
                        onPlayVideo = { video ->
                            focusManager.clearFocus()
                            restorePlayerIfAutoMinimized()
                            viewModel.playYouTubeVideo(video)
                        },
                        onStartGoogleLogin = viewModel::startGoogleDeviceLogin,
                        onCancelGoogleLogin = viewModel::cancelGoogleLogin,
                        onSignOutGoogle = viewModel::signOutGoogle,
                        offlineVideos = offlineVideos,
                        offlineDownloads = offlineDownloads,
                        storageInfo = offlineStorageInfo,
                        watchProgressMap = watchProgressMap,
                        onDownloadOffline = viewModel::downloadVideoForOffline,
                        onCancelOfflineDownload = viewModel::cancelOfflineDownload,
                        onPlayOfflineVideo = { entry ->
                            focusManager.clearFocus()
                            restorePlayerIfAutoMinimized()
                            viewModel.playOfflineVideo(entry)
                        },
                        onDeleteOfflineVideo = viewModel::deleteOfflineVideo,
                        onDeleteAllOfflineVideos = viewModel::deleteAllOfflineVideos,
                        onAddToPlayNext = viewModel::addToPlayNextQueue,
                        onMovePlayNext = viewModel::movePlayNextItem,
                        onMovePlayNextToFirst = viewModel::movePlayNextToFirst,
                        onRemovePlayNext = viewModel::removeFromPlayNextQueue,
                        onClearPlayNext = viewModel::clearPlayNextQueue,
                        onDismissStatusMessage = viewModel::dismissYouTubeStatusBanner
                    )
                }
                MainTab.RADIO -> {
                    val playingRadioUrl = (playerState.activeMedia as? ActiveMedia.Radio)?.station?.streamUrl
                    RadioScreen(
                        uiState = radioUi,
                        stations = radioStations,
                        categories = radioCategories,
                        playingStreamUrl = playingRadioUrl,
                        onSearchChange = viewModel::updateRadioSearch,
                        onSelectCategory = viewModel::selectRadioCategory,
                        onToggleFavorite = viewModel::toggleRadioFavorite,
                        onPlayStation = viewModel::playRadioStation,
                        onRefreshStations = viewModel::refreshRadioStations,
                        onDismissBanner = viewModel::dismissRadioBanner
                    )
                }
                MainTab.PREMIUM -> {
                    PremiumScreen(
                        uiState = premiumUiState,
                        onLogin = viewModel::loginPremium,
                        onVerifySession = viewModel::verifyPremiumSession,
                        onRequestPasswordReset = viewModel::requestPremiumPasswordReset,
                        onConfirmPasswordReset = viewModel::confirmPremiumPasswordReset,
                        onDownloadGmaps = viewModel::downloadAndInstallGmaps,
                        onOpenGmaps = viewModel::openInstalledGmaps,
                        onUpdateServerUrl = viewModel::updatePremiumServerUrl,
                        onLogout = viewModel::logoutPremium,
                        onRefreshInstalled = viewModel::refreshPremiumInstalled,
                        onClearBanner = viewModel::dismissPremiumBanner
                    )
                }
                MainTab.UPDATE -> {
                    UpdateScreen(
                        uiState = updaterUi,
                        selectedSubTab = selectedSettingsSubTab,
                        onSelectSubTab = viewModel::selectSettingsSubTab,
                        playerState = playerState,
                        dhizukuStatus = dhizukuStatus,
                        isDirectOwner = isDirectOwner,
                        hasUsageAccess = hasUsageAccess,
                        wifiUiState = wifiUiState,
                        serviceCenterUi = serviceCenterUi,
                        appManagerUi = appManagerUi,
                        managedApps = managedApps,
                        webRemoteStatus = webRemoteStatus,
                        onUrlChange = viewModel::updateUpdaterUrl,
                        onCheckUpdate = viewModel::checkForUpdate,
                        onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
                        onLaunchInstaller = { file -> viewModel.launchInstaller(file) },
                        onSaveToDownloads = { file -> viewModel.saveDownloadedApkToDownloads(file) },
                        onRefreshDhizuku = viewModel::refreshDhizukuAndApps,
                        onRequestDhizukuPermission = viewModel::requestDhizukuPermission,
                        onOpenDhizukuApp = { viewModel.openDhizukuApp() },
                        onOpenUsageAccess = { viewModel.openUsageAccessSettings() },
                        onAppSearchChange = viewModel::updateAppSearch,
                        onAppFilterChange = viewModel::updateAppFilter,
                        onToggleAppVisibility = viewModel::toggleAppVisibility,
                        onForceStopApp = viewModel::forceStopApp,
                        onDismissAppBanner = viewModel::dismissAppManagerBanner,
                        onRefreshHomeLauncher = viewModel::refreshHomeLauncher,
                        onSetRefreshLauncherAfterUpdate = viewModel::setRefreshLauncherAfterUpdate,
                        onRebootDevice = viewModel::rebootDeviceAsOwner,
                        onSetAudioGainDb = viewModel::setAudioGainDb,
                        onSetSystemVolumePercent = viewModel::setSystemVolumePercent,
                        onStepSystemVolume = viewModel::stepSystemVolume,
                        onRefreshSystemVolume = viewModel::refreshSystemVolume,
                        onSetAutoSystemVolume = viewModel::setAutoSystemVolume,
                        onSetYouTubeStartQualityMode = viewModel::setYouTubeStartQualityMode,
                        onRefreshServiceCenter = viewModel::refreshServiceCenter,
                        onCreateServiceBackup = viewModel::createServiceBackup,
                        onPrepareForServiceCenter = viewModel::prepareForServiceCenter,
                        onFactoryResetCar = viewModel::resetCarToFactoryStock,
                        onRestoreHiddenFromService = viewModel::restoreHiddenFromService,
                        onRestoreServiceFromLatest = viewModel::restoreServiceFromLatestBackup,
                        onDismissServiceBanner = viewModel::dismissServiceBanner,
                        onRefreshWifi = viewModel::refreshWifiStatus,
                        onToggleWifi = viewModel::toggleWifi,
                        onScanWifi = viewModel::scanWifiNetworks,
                        onConnectWifi = viewModel::connectWifiNetwork,
                        onSetAutoEnableWifi = viewModel::setAutoEnableWifiOnStart,
                        onSetAutoPromptWifiIfStopped = viewModel::setAutoPromptWifiIfStopped,
                        onSetAutoConnectPreferredWifi = viewModel::setAutoConnectPreferredWifi,
                        onSavePreferredWifi = viewModel::savePreferredWifi,
                        onOpenSystemWifiSettings = viewModel::openSystemWifiSettings,
                        onDismissWifiBanner = viewModel::dismissWifiBanner,
                        onToggleWebRemote = viewModel::toggleWebRemote,
                        onRefreshWebRemote = viewModel::refreshWebRemote
                    )
                }
            }
        }
    }
}

@Composable
private fun TopNavTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accentColor else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) Color(0xFF1A2536) else SurfaceElevated
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accentColor else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            val baseDensity = LocalBaseDensity.current ?: LocalDensity.current
            CompositionLocalProvider(LocalDensity provides baseDensity) {
                Text(
                    text = label,
                    color = if (selected) TextPrimary else TextSecondary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 17.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TopRemoteIconButton(
    active: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = when {
        selected -> AccentCyan
        active -> AccentCyan.copy(alpha = 0.65f)
        else -> BorderSubtle
    }
    Surface(
        modifier = Modifier
            .width(56.dp)
            .height(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) Color(0xFF1A2536) else SurfaceElevated
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.QrCode2,
                contentDescription = "Remote Control from Mobile",
                tint = if (selected || active) AccentCyan else TextSecondary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun TopUpdateIconButton(
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(56.dp)
            .height(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AccentCyan else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) Color(0xFF1A2536) else SurfaceElevated
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "ตั้งค่าและอัปเดตแอป",
                tint = if (selected) AccentCyan else TextSecondary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
