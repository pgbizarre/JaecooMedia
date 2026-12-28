package com.jaecoo.gmaps

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jaecoo.gmaps.music.DockedMusicBar
import com.jaecoo.gmaps.music.MusicPlayerManager
import com.jaecoo.gmaps.music.PopupMusicService
import com.jaecoo.gmaps.music.SmartTubeAuthManager
import com.jaecoo.gmaps.music.YouTubeMusicRepository
import com.jaecoo.gmaps.music.YouTubeMusicSheet
import com.jaecoo.gmaps.nav.AppDisplayMode
import com.jaecoo.gmaps.nav.MapLibreMapScreen
import com.jaecoo.gmaps.nav.MapLibreNavController
import com.jaecoo.gmaps.nav.MapsApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {

    private lateinit var controller: GeckoMapsController
    private lateinit var mapsApiClient: MapsApiClient
    private lateinit var navController: MapLibreNavController
    private lateinit var remoteServer: MapsRemoteServer
    private var pendingGeckoAndroidPermCallback: PermissionDelegate.Callback? = null

    private val _displayMode = MutableStateFlow(AppDisplayMode.MAPLIBRE)
    private val displayModeFlow: StateFlow<AppDisplayMode> = _displayMode.asStateFlow()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tvLoginJob: Job? = null
    private val showOverlayPermDialog = mutableStateOf(false)

    private val appInstance: JaecooGMapsApp
        get() = application as JaecooGMapsApp

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        controller.onLocationPermissionResult()
        if (controller.checkLocationPermission()) {
            navController.onPermissionGranted()
        }
    }

    private val genericPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        val cb = pendingGeckoAndroidPermCallback
        pendingGeckoAndroidPermCallback = null
        if (cb != null) {
            if (allGranted) cb.grant() else cb.reject()
        }
        controller.onLocationPermissionResult()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = GeckoMapsController(
            appContext = applicationContext,
            onRequestLocationPermission = { requestLocationPerms() },
            onRequestAndroidPermissions = { perms, cb ->
                pendingGeckoAndroidPermCallback?.reject()
                pendingGeckoAndroidPermCallback = cb
                genericPermissionLauncher.launch(perms)
            },
            onPlayStoreBlocked = {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "อยู่ในโหมดเว็บเบราว์เซอร์ (บล็อกการเปิด Play Store แล้ว)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        mapsApiClient = MapsApiClient(appInstance.premiumLicenseManager)
        navController = MapLibreNavController(applicationContext, mapsApiClient)

        remoteServer = MapsRemoteServer(
            context = applicationContext,
            controller = controller,
            navController = navController,
            mapsApiClient = mapsApiClient,
            displayModeFlow = displayModeFlow,
            onSwitchDisplayMode = { mode -> switchDisplayMode(mode) },
            authManager = appInstance.authManager,
            musicRepository = appInstance.musicRepository,
            musicPlayer = appInstance.musicPlayerManager,
            onTogglePopup = { toggleMusicPopup() },
            onStartTvLogin = { startTvLogin() }
        )

        appScope.launch {
            val ok = appInstance.premiumLicenseManager.verifyOnStartup()
            if (ok) {
                remoteServer.start()
            }
        }

        if (!controller.checkLocationPermission()) {
            requestLocationPerms()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (controller.ui.value.canGoBack) {
                    controller.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setContent {
            val needOverlayDialog by showOverlayPermDialog
            val licenseUi by appInstance.premiumLicenseManager.ui.collectAsState()

            LaunchedEffect(licenseUi.isUnlocked) {
                if (licenseUi.isUnlocked) {
                    remoteServer.start()
                    if (!controller.checkLocationPermission()) {
                        requestLocationPerms()
                    }
                } else {
                    remoteServer.stop()
                    PopupMusicService.stop(this@MainActivity)
                }
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                if (!licenseUi.isUnlocked) {
                    PremiumLicenseGateScreen(
                        ui = licenseUi,
                        onLogin = { email, pw ->
                            appScope.launch { appInstance.premiumLicenseManager.login(email, pw) }
                        },
                        onRequestReset = { email ->
                            appScope.launch { appInstance.premiumLicenseManager.requestPasswordReset(email) }
                        },
                        onConfirmReset = { email, code, newPw ->
                            appScope.launch {
                                appInstance.premiumLicenseManager.confirmPasswordReset(email, code, newPw)
                            }
                        },
                        onUpdateServerUrl = { url ->
                            appInstance.premiumLicenseManager.updateServerUrl(url)
                        }
                    )
                } else {
                    val activeDisplayMode by displayModeFlow.collectAsState()
                    JaecooGMapsScreen(
                        controller = controller,
                        navController = navController,
                        displayMode = activeDisplayMode,
                        onSwitchDisplayMode = { mode -> switchDisplayMode(mode) },
                        remoteServer = remoteServer,
                        authManager = appInstance.authManager,
                        musicRepository = appInstance.musicRepository,
                        musicPlayer = appInstance.musicPlayerManager,
                        onRequestLocation = { requestLocationPerms() },
                        onStartTvLogin = { startTvLogin() },
                        onTogglePopup = { toggleMusicPopup() },
                        onStopMusic = {
                            PopupMusicService.stop(this)
                            appInstance.musicPlayerManager.stopAndClear()
                        }
                    )
                }

                if (needOverlayDialog) {
                    AlertDialog(
                        onDismissRequest = { showOverlayPermDialog.value = false },
                        containerColor = Color(0xFF111827),
                        title = {
                            Text("ต้องเปิดสิทธิ์แสดงหน้าต่างลอย (Popup)", color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold)
                        },
                        text = {
                            Text(
                                "กรุณาเปิดสิทธิ์ \"Appear on top / แสดงทับแอปอื่น\" ให้แอป JaecooGMaps ก่อน หรือรันคำสั่งใน Jaecoo Studio > ADB Shell:\n\nappops set com.jaecoo.gmaps SYSTEM_ALERT_WINDOW allow",
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showOverlayPermDialog.value = false
                                    runCatching {
                                        startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:$packageName")
                                            )
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22D3EE), contentColor = Color(0xFF06121E))
                            ) {
                                Text("ไปหน้าตั้งค่าอนุญาต", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            OutlinedButton(onClick = { showOverlayPermDialog.value = false }) {
                                Text("ปิด", color = Color(0xFF94A3B8))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (controller.checkLocationPermission()) {
            navController.onPermissionGranted()
        }
    }

    private fun startTvLogin() {
        tvLoginJob?.cancel()
        tvLoginJob = appScope.launch {
            appInstance.authManager.startAndPollDeviceLogin()
        }
    }

    private fun toggleMusicPopup(): Boolean {
        if (!Settings.canDrawOverlays(this)) {
            runOnUiThread {
                showOverlayPermDialog.value = true
            }
            return false
        }
        val active = appInstance.musicPlayerManager.state.value.isPopupActive
        if (active) {
            PopupMusicService.stop(this)
        } else {
            PopupMusicService.start(this)
        }
        return true
    }

    private fun switchDisplayMode(mode: AppDisplayMode) {
        _displayMode.value = mode
        when (mode) {
            AppDisplayMode.MAPLIBRE -> Unit
            AppDisplayMode.GOOGLE_WEB -> controller.loadMapsOnMain()
            AppDisplayMode.BROWSER -> controller.openBrowserHomeOnMain()
        }
    }

    override fun onDestroy() {
        pendingGeckoAndroidPermCallback?.reject()
        pendingGeckoAndroidPermCallback = null
        remoteServer.stop()
        navController.release()
        controller.release()
        super.onDestroy()
    }

    private fun requestLocationPerms() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
}

@Composable
private fun JaecooGMapsScreen(
    controller: GeckoMapsController,
    navController: MapLibreNavController,
    displayMode: AppDisplayMode,
    onSwitchDisplayMode: (AppDisplayMode) -> Unit,
    remoteServer: MapsRemoteServer,
    authManager: SmartTubeAuthManager,
    musicRepository: YouTubeMusicRepository,
    musicPlayer: MusicPlayerManager,
    onRequestLocation: () -> Unit,
    onStartTvLogin: () -> Unit,
    onTogglePopup: () -> Boolean,
    onStopMusic: () -> Unit
) {
    val ui by controller.ui.collectAsState()
    val remoteStatus by remoteServer.status.collectAsState()
    val musicState by musicPlayer.state.collectAsState()
    var isFullscreen by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf(ui.currentUrl) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(ui.currentUrl) {
        urlInput = ui.currentUrl
    }

    val bgDark = Color(0xFF0B1120)
    val barBg = Color(0xFF111827)
    val cyan = Color(0xFF22D3EE)
    val mint = Color(0xFF10B981)
    val violet = Color(0xFF8B5CF6)
    val amber = Color(0xFFF59E0B)

    if (showQrDialog) {
        val primaryUrl = remoteStatus.urls.firstOrNull()
        val qrBitmap = remember(primaryUrl) {
            primaryUrl?.let { QrCodeHelper.generateQrBitmap(it, 520)?.asImageBitmap() }
        }
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            containerColor = barBg,
            title = {
                Text(
                    text = "รีโมตจากมือถือ (สแกน QR Code)",
                    color = cyan,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "สแกนด้วยมือถือในวง Wi-Fi / Hotspot เดียวกัน เพื่อค้นหาปลายทาง Maps, เปิดเพลง YouTube Music, หรือยืนยัน Login TV Code (พอร์ต ${remoteStatus.port} แยกจาก JaecooMedia)",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center
                    )

                    if (qrBitmap != null && primaryUrl != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR Code สำหรับรีโมต JaecooGMaps",
                                modifier = Modifier.size(210.dp)
                            )
                        }
                        Text(
                            text = primaryUrl,
                            color = mint,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    } else {
                        Text(
                            text = remoteStatus.errorMessage
                                ?: "ยังไม่พบ IP Wi-Fi / Hotspot ของรถ กรุณาเชื่อมต่อเน็ตแล้วกดรีเฟรช IP",
                            color = amber,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showQrDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                ) {
                    Text("ปิด", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { remoteServer.refreshAddresses() }) {
                    Text("รีเฟรช IP", color = cyan)
                }
            }
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = bgDark) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = !isFullscreen) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(barBg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "JaecooGMaps",
                                color = cyan,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp
                            )

                            Spacer(Modifier.width(4.dp))

                            if (displayMode != AppDisplayMode.MAPLIBRE) {
                                OutlinedButton(
                                    onClick = { controller.goBack() },
                                    enabled = ui.canGoBack,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(24.dp))
                                }

                                OutlinedButton(
                                    onClick = { controller.goForward() },
                                    enabled = ui.canGoForward,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", modifier = Modifier.size(24.dp))
                                }

                                OutlinedButton(
                                    onClick = { controller.reload() },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Reload", modifier = Modifier.size(24.dp))
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    showMusicSheet = false
                                    onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (displayMode == AppDisplayMode.MAPLIBRE) mint.copy(alpha = 0.28f) else Color(0xFF1E293B),
                                    contentColor = if (displayMode == AppDisplayMode.MAPLIBRE) mint else Color(0xFFCBD5E1)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("แผนที่หลัก", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    showMusicSheet = false
                                    onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (displayMode == AppDisplayMode.GOOGLE_WEB) amber.copy(alpha = 0.28f) else Color(0xFF1E293B),
                                    contentColor = if (displayMode == AppDisplayMode.GOOGLE_WEB) amber else Color(0xFFCBD5E1)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Google Maps", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    showMusicSheet = false
                                    onSwitchDisplayMode(AppDisplayMode.BROWSER)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (displayMode == AppDisplayMode.BROWSER) cyan.copy(alpha = 0.28f) else Color(0xFF1E293B),
                                    contentColor = if (displayMode == AppDisplayMode.BROWSER) cyan else Color(0xFFCBD5E1)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("เว็บไซต์", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = { showMusicSheet = !showMusicSheet },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (showMusicSheet || musicState.currentTrack != null) {
                                        Color(0xFFEF4444).copy(alpha = 0.24f)
                                    } else {
                                        Color(0xFF1E293B)
                                    },
                                    contentColor = if (showMusicSheet || musicState.currentTrack != null) Color(0xFFFCA5A5) else Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.LibraryMusic, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("YT Music", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            // Dedicated standalone Popup button
                            FilledTonalButton(
                                onClick = { onTogglePopup() },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (musicState.isPopupActive) cyan.copy(alpha = 0.26f) else violet.copy(alpha = 0.22f),
                                    contentColor = if (musicState.isPopupActive) cyan else Color(0xFFD8B4FE)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(23.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(if (musicState.isPopupActive) "ซ่อน Popup" else "Popup", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    showMusicSheet = false
                                    onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB)
                                    controller.loadGoogleLogin()
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = cyan.copy(alpha = 0.16f),
                                    contentColor = cyan
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("บัญชี Maps", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    remoteServer.refreshAddresses()
                                    showQrDialog = true
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = violet.copy(alpha = 0.22f),
                                    contentColor = Color(0xFFD8B4FE)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("รีโมตมือถือ", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 1)
                            }

                            // GPS Permission badge
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background((if (ui.hasLocationPermission) mint else amber).copy(alpha = 0.16f))
                                    .border(
                                        1.dp,
                                        (if (ui.hasLocationPermission) mint else amber).copy(alpha = 0.55f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable {
                                        if (!ui.hasLocationPermission) onRequestLocation() else controller.reload()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = if (ui.hasLocationPermission) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                                    contentDescription = "GPS",
                                    tint = if (ui.hasLocationPermission) mint else amber,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = if (ui.hasLocationPermission) "GPS พร้อม" else "อนุญาต GPS",
                                    color = if (ui.hasLocationPermission) mint else amber,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            OutlinedButton(
                                onClick = { isFullscreen = true },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.Fullscreen, contentDescription = "Fullscreen", modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("เต็มจอ", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        if (displayMode == AppDisplayMode.BROWSER) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF0F172A))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = urlInput,
                                        onValueChange = { urlInput = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        placeholder = {
                                            Text("พิมพ์ URL เว็บไซต์ หรือคำค้นหา Google...", fontSize = 13.sp, color = Color(0xFF64748B))
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Default.Language, contentDescription = null, tint = cyan, modifier = Modifier.size(18.dp))
                                        },
                                        trailingIcon = {
                                            if (urlInput.isNotEmpty()) {
                                                IconButton(onClick = { urlInput = "" }) {
                                                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = {
                                                focusManager.clearFocus()
                                                controller.openBrowserUrl(urlInput)
                                            }
                                        ),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = Color(0xFF1E293B),
                                            unfocusedContainerColor = Color(0xFF1E293B),
                                            focusedBorderColor = cyan,
                                            unfocusedBorderColor = Color(0xFF334155),
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color(0xFFE2E8F0)
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    )

                                    Button(
                                        onClick = {
                                            focusManager.clearFocus()
                                            controller.openBrowserUrl(urlInput)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E)),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Search, contentDescription = "Go", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("ไป", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    }
                                }

                                val bookmarks = remember {
                                    listOf(
                                        "Google" to "https://www.google.com/?hl=th",
                                        "YouTube Web" to "https://www.youtube.com",
                                        "Pantip" to "https://pantip.com",
                                        "ไทยรัฐ" to "https://www.thairath.co.th",
                                        "Sanook" to "https://www.sanook.com",
                                        "EV Station" to "https://www.plugshare.com"
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    bookmarks.forEach { (title, url) ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xFF1E293B))
                                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(999.dp))
                                                .clickable {
                                                    focusManager.clearFocus()
                                                    urlInput = url
                                                    controller.openBrowserUrl(url)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(title, color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        if (displayMode != AppDisplayMode.MAPLIBRE && ui.isLoading) {
                            LinearProgressIndicator(
                                progress = { (ui.progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp),
                                color = cyan,
                                trackColor = Color(0xFF1E293B)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (displayMode == AppDisplayMode.MAPLIBRE) {
                        MapLibreMapScreen(
                            navController = navController,
                            onFallbackGoogleSearch = { query ->
                                onSwitchDisplayMode(AppDisplayMode.GOOGLE_WEB)
                                if (query.isNotBlank()) {
                                    controller.openPlaceOrLinkOnMain(query, navigate = false)
                                }
                            }
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                GeckoView(ctx).apply {
                                    keepScreenOn = true
                                    setSession(controller.session)
                                }
                            },
                            onRelease = { gv ->
                                gv.releaseSession()
                            }
                        )

                        val parsedGoogle = remember(ui.currentUrl) {
                            MapsApiClient.parseGoogleMapsCoordinates(ui.currentUrl)
                        }
                        if (displayMode == AppDisplayMode.GOOGLE_WEB && parsedGoogle != null) {
                            Button(
                                onClick = {
                                    navController.routeToCoordinates(
                                        parsedGoogle.lat,
                                        parsedGoogle.lon,
                                        parsedGoogle.label
                                    )
                                    onSwitchDisplayMode(AppDisplayMode.MAPLIBRE)
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016)),
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = "🚗 นำทางด้วยแผนที่ลื่น (${parsedGoogle.label})",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }

                    if (showMusicSheet) {
                        YouTubeMusicSheet(
                            authManager = authManager,
                            musicRepository = musicRepository,
                            musicPlayer = musicPlayer,
                            onStartTvLogin = onStartTvLogin,
                            onTogglePopup = { onTogglePopup() },
                            onClose = { showMusicSheet = false }
                        )
                    }
                }

                // Docked Music Bar sits below Maps so user can view Maps + control Music on the same screen
                DockedMusicBar(
                    musicState = musicState,
                    onPrev = { musicPlayer.playPrevious() },
                    onTogglePlayPause = { musicPlayer.togglePlayPause() },
                    onNext = { musicPlayer.playNext() },
                    onOpenMusicSheet = { showMusicSheet = true },
                    onTogglePopup = { onTogglePopup() },
                    onStop = onStopMusic
                )
            }

            // Floating restore button when in fullscreen mode
            if (isFullscreen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(barBg.copy(alpha = 0.88f))
                        .border(1.dp, cyan.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .clickable { isFullscreen = false }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.FullscreenExit, contentDescription = "Exit Fullscreen", tint = cyan, modifier = Modifier.size(18.dp))
                    Text("แสดงแถบเมนู", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
