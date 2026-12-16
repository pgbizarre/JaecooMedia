package com.jaecoo.gmaps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.NavigationDelegate.LoadRequest
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebExtension
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class BrowserMode {
    MAPS,
    BROWSER
}

data class MapsUiState(
    val currentUrl: String = GeckoMapsController.URL_MAPS,
    val pageTitle: String = "",
    val browserMode: BrowserMode = BrowserMode.MAPS,
    val isLoading: Boolean = true,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val remoteBridgeReady: Boolean = false
)

/**
 * Ensures a single GeckoRuntime instance per process across Activity recreations.
 */
object GeckoRuntimeHolder {
    @Volatile
    private var runtime: GeckoRuntime? = null

    fun get(context: Context): GeckoRuntime {
        runtime?.let { return it }
        synchronized(this) {
            runtime?.let { return it }
            val settings = GeckoRuntimeSettings.Builder()
                .consoleOutput(false)
                .build()
            return GeckoRuntime.create(context.applicationContext, settings).also {
                runtime = it
            }
        }
    }
}

/**
 * Owns the GeckoSession lifecycle, location permission bridging, safe URL routing,
 * and WebExtension remote input port for Google Maps Web & Google Sign-In.
 */
class GeckoMapsController(
    private val appContext: Context,
    private val onRequestLocationPermission: () -> Unit,
    private val onRequestAndroidPermissions: (Array<String>, PermissionDelegate.Callback) -> Unit,
    private val onPlayStoreBlocked: () -> Unit = {}
) {
    companion object {
        const val URL_MAPS = "https://maps.google.com/?hl=th"
        const val URL_BROWSER_HOME = "https://www.google.com/?hl=th"
        const val URL_GOOGLE_LOGIN = "https://accounts.google.com/"
        private const val ADDON_URI = "resource://android/assets/gmaps_addon/"
        private const val ADDON_ID = "jaecoo-gmaps-remote@jaecoo.com"
        private const val NATIVE_APP_ID = "jaecoogmaps"
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _ui = MutableStateFlow(
        MapsUiState(hasLocationPermission = checkLocationPermission())
    )
    val ui: StateFlow<MapsUiState> = _ui.asStateFlow()

    private val pendingGeoRequests = mutableListOf<GeckoResult<Int>>()

    @Volatile
    private var activeAddonPort: WebExtension.Port? = null

    val session: GeckoSession = createSession()

    private fun createSession(): GeckoSession {
        // Desktop UA avoids Google Maps Web's "Open in Google Maps app" popup and Play Store redirects.
        val settings = GeckoSessionSettings.Builder()
            .useTrackingProtection(false)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .build()

        val runtime = GeckoRuntimeHolder.get(appContext)
        val geckoSession = GeckoSession(settings).apply {
            progressDelegate = object : GeckoSession.ProgressDelegate {
                override fun onPageStart(session: GeckoSession, url: String) {
                    _ui.update { it.copy(currentUrl = url, isLoading = true) }
                }

                override fun onPageStop(session: GeckoSession, success: Boolean) {
                    _ui.update { it.copy(isLoading = false, progress = 100) }
                }

                override fun onProgressChange(session: GeckoSession, progress: Int) {
                    _ui.update { it.copy(progress = progress) }
                }
            }

            navigationDelegate = object : GeckoSession.NavigationDelegate {
                override fun onLocationChange(
                    session: GeckoSession,
                    url: String?,
                    perms: MutableList<ContentPermission>,
                    hasUserGesture: Boolean
                ) {
                    if (!url.isNullOrBlank()) {
                        _ui.update { it.copy(currentUrl = url) }
                    }
                }

                override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                    _ui.update { it.copy(canGoBack = canGoBack) }
                }

                override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                    _ui.update { it.copy(canGoForward = canGoForward) }
                }

                override fun onLoadRequest(
                    session: GeckoSession,
                    request: LoadRequest
                ): GeckoResult<AllowOrDeny> {
                    val uri = request.uri
                    if (isPlayStoreOrAppRedirect(uri)) {
                        onPlayStoreBlocked()
                        return GeckoResult.deny()
                    }
                    if (uri.startsWith("http://") || uri.startsWith("https://")) {
                        return GeckoResult.allow()
                    }
                    // Only follow intent:// fallback if it stays on web (never Play Store)
                    if (uri.startsWith("intent://")) {
                        val fallback = extractBrowserFallbackUrl(uri)
                        if (fallback != null && !isPlayStoreOrAppRedirect(fallback)) {
                            session.loadUri(fallback)
                        } else {
                            onPlayStoreBlocked()
                        }
                    }
                    return GeckoResult.deny()
                }

                override fun onNewSession(
                    session: GeckoSession,
                    uri: String
                ): GeckoResult<GeckoSession>? {
                    if (!isPlayStoreOrAppRedirect(uri) &&
                        (uri.startsWith("http://") || uri.startsWith("https://"))
                    ) {
                        session.loadUri(uri)
                    } else if (isPlayStoreOrAppRedirect(uri)) {
                        onPlayStoreBlocked()
                    }
                    return null
                }
            }

            contentDelegate = object : GeckoSession.ContentDelegate {
                override fun onTitleChange(session: GeckoSession, title: String?) {
                    _ui.update { it.copy(pageTitle = title.orEmpty()) }
                }
            }

            permissionDelegate = object : PermissionDelegate {
                override fun onAndroidPermissionsRequest(
                    session: GeckoSession,
                    permissions: Array<out String>?,
                    callback: PermissionDelegate.Callback
                ) {
                    val list = permissions?.map { it }?.toTypedArray() ?: emptyArray()
                    if (list.isEmpty()) {
                        callback.grant()
                        return
                    }
                    onRequestAndroidPermissions(list, callback)
                }

                override fun onContentPermissionRequest(
                    session: GeckoSession,
                    perm: ContentPermission
                ): GeckoResult<Int> {
                    return when (perm.permission) {
                        PermissionDelegate.PERMISSION_GEOLOCATION -> {
                            if (checkLocationPermission()) {
                                GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
                            } else {
                                val deferred = GeckoResult<Int>()
                                synchronized(pendingGeoRequests) {
                                    pendingGeoRequests.add(deferred)
                                }
                                onRequestLocationPermission()
                                deferred
                            }
                        }
                        PermissionDelegate.PERMISSION_PERSISTENT_STORAGE ->
                            GeckoResult.fromValue(ContentPermission.VALUE_ALLOW)
                        else -> GeckoResult.fromValue(ContentPermission.VALUE_DENY)
                    }
                }
            }
        }

        installRemoteExtension(runtime, geckoSession)
        geckoSession.open(runtime)
        geckoSession.loadUri(URL_MAPS)
        return geckoSession
    }

    private fun installRemoteExtension(runtime: GeckoRuntime, geckoSession: GeckoSession) {
        runtime.webExtensionController
            .ensureBuiltIn(ADDON_URI, ADDON_ID)
            .accept { extension ->
                if (extension != null) {
                    val delegate = object : WebExtension.MessageDelegate {
                        override fun onConnect(port: WebExtension.Port) {
                            activeAddonPort = port
                            _ui.update { it.copy(remoteBridgeReady = true) }
                            port.setDelegate(object : WebExtension.PortDelegate {
                                override fun onDisconnect(disconnectedPort: WebExtension.Port) {
                                    if (activeAddonPort === disconnectedPort) {
                                        activeAddonPort = null
                                        _ui.update { it.copy(remoteBridgeReady = false) }
                                    }
                                }
                            })
                        }
                    }
                    mainHandler.post {
                        geckoSession.webExtensionController.setMessageDelegate(
                            extension,
                            delegate,
                            NATIVE_APP_ID
                        )
                    }
                }
            }
    }

    fun checkLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun onLocationPermissionResult() {
        val granted = checkLocationPermission()
        _ui.update { it.copy(hasLocationPermission = granted) }
        val pending: List<GeckoResult<Int>>
        synchronized(pendingGeoRequests) {
            pending = pendingGeoRequests.toList()
            pendingGeoRequests.clear()
        }
        val decision = if (granted) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY
        pending.forEach { it.complete(decision) }
    }

    fun loadMaps() {
        _ui.update { it.copy(browserMode = BrowserMode.MAPS) }
        session.loadUri(URL_MAPS)
    }

    fun openBrowserHome() {
        val wasMaps = ui.value.browserMode == BrowserMode.MAPS ||
            ui.value.currentUrl.contains("maps.google.")
        _ui.update { it.copy(browserMode = BrowserMode.BROWSER) }
        if (wasMaps) {
            session.loadUri(URL_BROWSER_HOME)
        }
    }

    fun openBrowserUrl(rawInput: String) {
        val target = normalizeWebInput(rawInput)
        _ui.update { it.copy(browserMode = BrowserMode.BROWSER) }
        session.loadUri(target)
    }

    fun loadGoogleLogin() {
        session.loadUri(URL_GOOGLE_LOGIN)
    }

    fun reload() {
        session.reload()
    }

    fun goBack() {
        session.goBack()
    }

    fun goForward() {
        session.goForward()
    }

    fun loadMapsOnMain() {
        mainHandler.post { loadMaps() }
    }

    fun openBrowserUrlOnMain(rawInput: String) {
        mainHandler.post { openBrowserUrl(rawInput) }
    }

    fun openBrowserHomeOnMain() {
        mainHandler.post {
            _ui.update { it.copy(browserMode = BrowserMode.BROWSER) }
            session.loadUri(URL_BROWSER_HOME)
        }
    }

    fun loadGoogleLoginOnMain() {
        mainHandler.post { loadGoogleLogin() }
    }

    fun reloadOnMain() {
        mainHandler.post { reload() }
    }

    fun goBackOnMain() {
        mainHandler.post { goBack() }
    }

    fun goForwardOnMain() {
        mainHandler.post { goForward() }
    }

    private fun normalizeWebInput(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return URL_BROWSER_HOME
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return if (isPlayStoreOrAppRedirect(trimmed)) URL_BROWSER_HOME else trimmed
        }
        val looksLikeDomain = !trimmed.contains(' ') &&
            trimmed.contains('.') &&
            !trimmed.startsWith(".") &&
            !trimmed.endsWith(".")
        if (looksLikeDomain) {
            val candidate = "https://$trimmed"
            return if (isPlayStoreOrAppRedirect(candidate)) URL_BROWSER_HOME else candidate
        }
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return "https://www.google.com/search?q=$encoded&hl=th"
    }

    fun openPlaceOrLinkOnMain(queryOrUrl: String, navigate: Boolean) {
        val trimmed = queryOrUrl.trim()
        val targetUrl = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (isPlayStoreOrAppRedirect(trimmed)) URL_MAPS else trimmed
        } else {
            val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
            if (navigate) {
                "https://www.google.com/maps/dir/?api=1&destination=$encoded&hl=th"
            } else {
                "https://www.google.com/maps/search/?api=1&query=$encoded&hl=th"
            }
        }
        _ui.update { it.copy(browserMode = BrowserMode.MAPS) }
        mainHandler.post { session.loadUri(targetUrl) }
    }

    fun sendRemoteTextOnMain(text: String, submit: Boolean, fieldHint: String): Boolean {
        val port = activeAddonPort ?: return false
        val payload = JSONObject()
            .put("type", "type_text")
            .put("text", text)
            .put("submit", submit)
            .put("fieldHint", fieldHint)
        mainHandler.post {
            runCatching { port.postMessage(payload) }
        }
        return true
    }

    fun release() {
        activeAddonPort = null
        session.close()
    }

    private fun isPlayStoreOrAppRedirect(uri: String): Boolean {
        val lower = uri.lowercase()
        if (lower.startsWith("market://") || lower.startsWith("google.navigation:")) {
            return true
        }
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return false
        val host = parsed.host?.lowercase().orEmpty()
        return host == "play.google.com" || host == "market.android.com"
    }

    private fun extractBrowserFallbackUrl(intentUri: String): String? {
        val marker = "S.browser_fallback_url="
        val idx = intentUri.indexOf(marker)
        if (idx < 0) return null
        val rest = intentUri.substring(idx + marker.length)
        val end = rest.indexOf(';')
        val encoded = if (end >= 0) rest.substring(0, end) else rest
        val decoded = runCatching {
            URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return null
        return decoded.takeIf {
            val scheme = Uri.parse(it).scheme
            scheme == "http" || scheme == "https"
        }
    }
}
