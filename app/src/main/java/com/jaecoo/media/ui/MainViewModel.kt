package com.jaecoo.media.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jaecoo.media.JaecooMediaApp
import com.jaecoo.media.data.ActiveMedia
import com.jaecoo.media.data.InstallEventBus
import com.jaecoo.media.data.InstallSessionEvent
import com.jaecoo.media.data.M3uChannel
import com.jaecoo.media.data.M3uProfile
import com.jaecoo.media.data.OfflineVideoItem
import com.jaecoo.media.data.RadioStation
import com.jaecoo.media.data.ServiceCleanMode
import com.jaecoo.media.data.UpdateInfo
import com.jaecoo.media.data.YouTubeChannelItem
import com.jaecoo.media.data.YouTubeFeedTab
import com.jaecoo.media.data.YouTubeSubCategory
import com.jaecoo.media.data.YouTubeVideoItem
import com.jaecoo.media.data.youTubeSubCategoriesForTab
import com.jaecoo.media.dhizuku.AppRunState
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.dhizuku.DhizukuStatus
import com.jaecoo.media.dhizuku.ManagedAppItem
import com.jaecoo.media.player.YouTubeStartQualityMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

enum class MainTab {
    M3U,
    YOUTUBE,
    RADIO,
    PREMIUM,
    UPDATE
}

enum class SettingsSubTab {
    WIFI,
    AUDIO,
    HIDE_APPS,
    SERVICE_CENTER,
    OTA_UPDATE,
    BUY_ME_COFFEE
}

data class RadioUiState(
    val searchQuery: String = "",
    val selectedCategory: String = "ทั้งหมด",
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class YouTubeUiState(
    val query: String = "",
    val selectedFeedTab: YouTubeFeedTab = YouTubeFeedTab.HOME,
    val selectedSubCategoryIds: Map<YouTubeFeedTab, String> = emptyMap(),
    val isSearchMode: Boolean = false,
    val videos: List<YouTubeVideoItem> = emptyList(),
    val channels: List<YouTubeChannelItem> = emptyList(),
    val openedChannel: YouTubeChannelItem? = null,
    val searchHistory: List<String> = emptyList(),
    val currentPage: Int = 1,
    val continuationToken: String? = null,
    val continuationIsSearch: Boolean = false,
    val isLoadingList: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isExtractingStream: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    companion object {
        const val PAGE_SIZE = 20
    }
}

data class M3uUiState(
    val openedProfileId: String? = null,
    val searchQuery: String = "",
    val selectedCategory: String = "ทั้งหมด",
    val isGridView: Boolean = true,
    val isImporting: Boolean = false,
    val scannedFiles: List<File> = emptyList(),
    val isScanningFiles: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class UpdaterUiState(
    val urlInput: String = "",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val updateInfo: UpdateInfo? = null,
    val downloadedApk: File? = null,
    val refreshLauncherAfterUpdate: Boolean = true,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

enum class AppFilterMode(val label: String, val labelEn: String) {
    USER("แอปที่ติดตั้ง", "Installed Apps"),
    RUNNING("ที่เปิดอยู่", "Running"),
    HIDDEN("ที่ซ่อนอยู่", "Hidden"),
    ALL("ทั้งหมด (รวมระบบ)", "All (Incl. System)")
}

data class AppManagerUiState(
    val apps: List<ManagedAppItem> = emptyList(),
    val searchQuery: String = "",
    val filterMode: AppFilterMode = AppFilterMode.USER,
    val isLoading: Boolean = false,
    val togglingPackage: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as JaecooMediaApp
    val playerManager = app.playerManager
    private val m3uRepository = app.m3uRepository
    private val radioRepository = app.radioRepository
    private val youTubeRepository = app.youTubeRepository
    private val offlineVideoManager = app.offlineVideoManager
    private val authManager = app.smartTubeAuthManager
    private val appUpdater = app.appUpdater
    private val dhizukuAppManager = app.dhizukuAppManager
    private val premiumManager = app.premiumManager
    private val wifiControlManager = app.wifiControlManager
    private val serviceCenterManager = app.serviceCenterManager
    private val webRemoteServer = app.webRemoteServer

    val playerState = playerManager.uiState
    val profiles: StateFlow<List<M3uProfile>> = m3uRepository.profiles
    val googleAccountState = authManager.accountState
    val dhizukuStatus = dhizukuAppManager.status
    val isDirectOwner = dhizukuAppManager.isDirectOwner
    val hasUsageAccess = dhizukuAppManager.hasUsageAccess
    val wifiUiState = wifiControlManager.uiState
    val serviceCenterUi = serviceCenterManager.uiState
    val webRemoteStatus = webRemoteServer.status
    val premiumUiState = premiumManager.uiState
    val offlineVideos = offlineVideoManager.offlineVideos
    val offlineDownloads = offlineVideoManager.activeDownloads
    val offlineStorageInfo = offlineVideoManager.storageInfo
    val watchProgressMap = youTubeRepository.watchProgressMap

    private val _selectedTab = MutableStateFlow(MainTab.M3U)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _settingsSubTab = MutableStateFlow(SettingsSubTab.WIFI)
    val settingsSubTab: StateFlow<SettingsSubTab> = _settingsSubTab.asStateFlow()

    @Volatile
    private var didHandleInitialLaunchWifi = false

    private val ytPrefs = app.getSharedPreferences("youtube_prefs", Context.MODE_PRIVATE)

    private val _m3uUi = MutableStateFlow(M3uUiState())
    val m3uUi: StateFlow<M3uUiState> = _m3uUi.asStateFlow()

    private val _ytUi = MutableStateFlow(YouTubeUiState(searchHistory = loadSearchHistory()))
    val ytUi: StateFlow<YouTubeUiState> = _ytUi.asStateFlow()

    private val _radioUi = MutableStateFlow(RadioUiState())
    val radioUi: StateFlow<RadioUiState> = _radioUi.asStateFlow()

    val radioCategories: StateFlow<List<String>> = radioRepository.stations
        .combine(_radioUi) { list, _ ->
            val cats = list.map { it.category }.filter { it.isNotBlank() }.distinct()
            listOf("ทั้งหมด", "★ ช่องโปรด") + cats
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), listOf("ทั้งหมด", "★ ช่องโปรด"))

    val filteredRadioStations: StateFlow<List<RadioStation>> = combine(radioRepository.stations, _radioUi) { list, ui ->
        val q = ui.searchQuery.trim().lowercase()
        list.filter { st ->
            when (ui.selectedCategory) {
                "ทั้งหมด" -> true
                "★ ช่องโปรด" -> st.isFavorite
                else -> st.category == ui.selectedCategory
            }
        }.filter { st ->
            q.isEmpty() ||
                st.name.lowercase().contains(q) ||
                st.tags.lowercase().contains(q) ||
                st.state.lowercase().contains(q) ||
                st.category.lowercase().contains(q)
        }.sortedByDescending { it.isFavorite }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _updaterUi = MutableStateFlow(
        UpdaterUiState(urlInput = appUpdater.getSavedUpdateUrl())
    )
    val updaterUi: StateFlow<UpdaterUiState> = _updaterUi.asStateFlow()

    private val _appManagerUi = MutableStateFlow(AppManagerUiState())
    val appManagerUi: StateFlow<AppManagerUiState> = _appManagerUi.asStateFlow()

    val filteredManagedApps: StateFlow<List<ManagedAppItem>> = _appManagerUi
        .combine(_appManagerUi) { ui, _ ->
            val q = ui.searchQuery.trim().lowercase()
            ui.apps.filter { item ->
                when (ui.filterMode) {
                    AppFilterMode.USER -> !item.isSystemApp || !item.isEnabled
                    AppFilterMode.RUNNING -> item.isEnabled && (
                        item.runState == AppRunState.ACTIVE_NOW ||
                            item.runState == AppRunState.BACKGROUND_IDLE
                        )
                    AppFilterMode.HIDDEN -> !item.isEnabled
                    AppFilterMode.ALL -> true
                }
            }.filter { item ->
                q.isEmpty() ||
                    item.label.lowercase().contains(q) ||
                    item.packageName.lowercase().contains(q)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val openedProfile: StateFlow<M3uProfile?> = combine(profiles, _m3uUi) { list, ui ->
        ui.openedProfileId?.let { id -> list.firstOrNull { it.id == id } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<List<String>> = openedProfile
        .combine(_m3uUi) { profile, _ ->
            val channels = profile?.channels.orEmpty()
            val groups = channels.map { it.group }.distinct().sorted()
            listOf("ทั้งหมด", "รายการโปรด") + groups
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), listOf("ทั้งหมด", "รายการโปรด"))

    val filteredChannels: StateFlow<List<M3uChannel>> = combine(openedProfile, _m3uUi) { profile, ui ->
        val channels = profile?.channels.orEmpty()
        val query = ui.searchQuery.trim().lowercase()
        channels
            .filter { ch ->
                when (ui.selectedCategory) {
                    "ทั้งหมด" -> true
                    "รายการโปรด" -> ch.isFavorite
                    else -> ch.group == ui.selectedCategory
                }
            }
            .filter { ch ->
                query.isEmpty() ||
                    ch.name.lowercase().contains(query) ||
                    ch.group.lowercase().contains(query)
            }
            .sortedByDescending { it.isFavorite }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var hasLoadedInitialYouTube = false
    private var loginJob: Job? = null
    private var playExtractJob: Job? = null

    init {
        viewModelScope.launch {
            InstallEventBus.events.collect { ev ->
                when (ev) {
                    InstallSessionEvent.Success -> {
                        _updaterUi.update {
                            it.copy(errorMessage = null, statusMessage = "อัปเดต JaecooMedia สำเร็จ!")
                        }
                    }
                    is InstallSessionEvent.Failure -> {
                        _updaterUi.update {
                            it.copy(errorMessage = ev.message, statusMessage = null)
                        }
                    }
                    is InstallSessionEvent.NeedUserConfirm -> Unit
                }
            }
        }
        viewModelScope.launch {
            playerManager.youTubeEndedEvents.collect { endedUrl ->
                playNextRandomYouTubeVideo(endedUrl)
            }
        }
        viewModelScope.launch {
            playerManager.youTubeRecoveryEvents.collect { req ->
                recoverYouTubePlayback(req.video, req.seekPositionMs, req.failedClient)
            }
        }
        viewModelScope.launch {
            playerManager.youTubeSkipEvents.collect { delta ->
                if (delta < 0) {
                    playPreviousYouTubeVideo()
                } else {
                    playNextYouTubeVideo()
                }
            }
        }
        viewModelScope.launch {
            playerManager.youTubePlayItemEvents.collect { video ->
                playYouTubeVideo(video)
            }
        }
        viewModelScope.launch {
            playerManager.playNextQueue.collect { queue ->
                _ytUi.update { cur ->
                    if (cur.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT && !cur.isSearchMode) {
                        cur.copy(videos = queue)
                    } else {
                        cur
                    }
                }
            }
        }
    }

    private fun preferredStartHeightForMode(): Int {
        return when (playerManager.uiState.value.youtubeStartQualityMode) {
            YouTubeStartQualityMode.FIXED_480, YouTubeStartQualityMode.AUTO_480_TO_720 -> 480
            YouTubeStartQualityMode.FIXED_720 -> 720
        }
    }

    private fun recoverYouTubePlayback(
        video: YouTubeVideoItem,
        seekPositionMs: Long,
        failedClient: String
    ) {
        viewModelScope.launch {
            val excluded = if (failedClient.isNotBlank()) setOf(failedClient) else emptySet()
            youTubeRepository.extractStreams(
                videoUrl = video.url,
                bypassNewPipe = false,
                preferredStartHeight = preferredStartHeightForMode(),
                isLiveHint = video.isLive,
                excludeClients = excluded
            )
                .onSuccess { extracted ->
                    val mergedVideo = if (extracted.video.channelId.isBlank() && video.channelId.isNotBlank()) {
                        extracted.video.copy(channelId = video.channelId)
                    } else {
                        extracted.video
                    }
                    playerManager.playYouTube(
                        video = mergedVideo,
                        options = extracted.options,
                        audioTracks = extracted.audioTracks,
                        selectedAudioIndex = extracted.selectedAudioIndex,
                        relatedVideos = extracted.relatedVideos,
                        preferredHeight = 720,
                        initialSeekPositionMs = if (mergedVideo.isLive) 0L else seekPositionMs,
                        isRecoveryAttempt = true,
                        tracking = extracted.tracking,
                        sourceClient = extracted.sourceClient
                    )
                }
                .onFailure { err ->
                    val msg = formatNetworkError("ไม่สามารถเล่นวิดีโอได้", err)
                    playerManager.reportPlaybackError(msg)
                    _ytUi.update {
                        it.copy(
                            isExtractingStream = false,
                            errorMessage = msg
                        )
                    }
                }
        }
    }

    fun toggleM3uLayoutMode() {
        _m3uUi.update { it.copy(isGridView = !it.isGridView) }
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
        if (tab == MainTab.YOUTUBE && !hasLoadedInitialYouTube) {
            hasLoadedInitialYouTube = true
            selectYouTubeFeedTab(YouTubeFeedTab.HOME)
        }
        if (tab == MainTab.PREMIUM) {
            premiumManager.refreshInstalledStatus()
            viewModelScope.launch {
                if (premiumUiState.value.isLoggedIn) {
                    premiumManager.verifySession()
                }
            }
        }
        if (tab == MainTab.UPDATE) {
            refreshDhizukuAndApps()
            refreshWebRemote()
            refreshWifiStatus()
            playerManager.refreshSystemVolumeState()
        }
    }

    fun selectSettingsSubTab(subTab: SettingsSubTab) {
        _settingsSubTab.value = subTab
    }

    fun handleInitialAppLaunch(fromPostUpdate: Boolean) {
        if (fromPostUpdate) {
            didHandleInitialLaunchWifi = true
            openOtaUpdateTabAfterUpdate()
            return
        }
        if (didHandleInitialLaunchWifi) return
        didHandleInitialLaunchWifi = true
        if (!wifiControlManager.isWifiConnectedNow()) {
            wifiControlManager.openSystemWifiSettings()
        }
    }

    fun openOtaUpdateTabAfterUpdate() {
        _settingsSubTab.value = SettingsSubTab.OTA_UPDATE
        selectTab(MainTab.UPDATE)
        _updaterUi.update {
            it.copy(
                errorMessage = null,
                statusMessage = "อัปเดตเป็น JaecooMedia v${com.jaecoo.media.BuildConfig.VERSION_NAME} สำเร็จแล้ว!"
            )
        }
    }

    // --- M3U Profile Actions ---

    fun openProfile(profileId: String) {
        _m3uUi.update {
            it.copy(
                openedProfileId = profileId,
                searchQuery = "",
                selectedCategory = "ทั้งหมด",
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    fun closeProfile() {
        _m3uUi.update {
            it.copy(
                openedProfileId = null,
                searchQuery = "",
                selectedCategory = "ทั้งหมด",
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    fun updateM3uSearch(query: String) {
        _m3uUi.update { it.copy(searchQuery = query) }
    }

    fun selectM3uCategory(category: String) {
        _m3uUi.update { it.copy(selectedCategory = category) }
    }

    fun addUrlProfile(name: String, url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.addUrlProfile(name, url)
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            openedProfileId = profile.id,
                            selectedCategory = "ทั้งหมด",
                            statusMessage = "บันทึกโปรไฟล์ \"${profile.name}\" (${profile.channels.size} ช่อง)"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update {
                        it.copy(isImporting = false, errorMessage = err.message ?: "โหลดลิงก์ M3U ไม่สำเร็จ")
                    }
                }
        }
    }

    fun updateProfile(profileId: String, newName: String, newLocation: String) {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.updateProfile(profileId, newName, newLocation)
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            statusMessage = "อัปเดตโปรไฟล์ \"${profile.name}\" แล้ว (${profile.channels.size} ช่อง)"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update {
                        it.copy(isImporting = false, errorMessage = err.message ?: "แก้ไขโปรไฟล์ไม่สำเร็จ")
                    }
                }
        }
    }

    fun refreshProfile(profileId: String) {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.refreshProfile(profileId)
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            statusMessage = "รีเฟรช \"${profile.name}\" แล้ว (${profile.channels.size} ช่อง)"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update {
                        it.copy(isImporting = false, errorMessage = err.message ?: "รีเฟรชโปรไฟล์ไม่สำเร็จ")
                    }
                }
        }
    }

    fun deleteProfile(profileId: String) {
        m3uRepository.deleteProfile(profileId)
        _m3uUi.update {
            it.copy(
                openedProfileId = if (it.openedProfileId == profileId) null else it.openedProfileId,
                statusMessage = "ลบโปรไฟล์แล้ว"
            )
        }
    }

    fun importM3uUri(customName: String?, uri: Uri) {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.addUriProfile(customName, uri)
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            openedProfileId = profile.id,
                            selectedCategory = "ทั้งหมด",
                            statusMessage = "นำเข้า \"${profile.name}\" สำเร็จ ${profile.channels.size} ช่อง"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update {
                        it.copy(isImporting = false, errorMessage = err.message ?: "เปิดไฟล์ M3U ไม่สำเร็จ")
                    }
                }
        }
    }

    fun importLocalFile(file: File) {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.addLocalFileProfile(file)
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            openedProfileId = profile.id,
                            selectedCategory = "ทั้งหมด",
                            statusMessage = "นำเข้า \"${profile.name}\" สำเร็จ ${profile.channels.size} ช่อง"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update {
                        it.copy(isImporting = false, errorMessage = err.message ?: "เปิดไฟล์ไม่สำเร็จ")
                    }
                }
        }
    }

    fun scanLocalM3uFiles() {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isScanningFiles = true) }
            val files = m3uRepository.scanCommonM3uFiles()
            _m3uUi.update { it.copy(isScanningFiles = false, scannedFiles = files) }
        }
    }

    fun loadDemoProfile() {
        viewModelScope.launch {
            _m3uUi.update { it.copy(isImporting = true, errorMessage = null, statusMessage = null) }
            m3uRepository.addDemoProfile()
                .onSuccess { profile ->
                    _m3uUi.update {
                        it.copy(
                            isImporting = false,
                            openedProfileId = profile.id,
                            statusMessage = "เพิ่มโปรไฟล์ทดสอบแล้ว (${profile.channels.size} ช่อง)"
                        )
                    }
                }
                .onFailure { err ->
                    _m3uUi.update { it.copy(isImporting = false, errorMessage = err.message) }
                }
        }
    }

    fun toggleFavorite(channel: M3uChannel) {
        m3uRepository.toggleFavorite(channel)
    }

    fun playM3uChannel(channel: M3uChannel) {
        playerManager.playM3u(channel)
    }

    fun dismissM3uBanner() {
        _m3uUi.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun showM3uError(message: String) {
        _m3uUi.update { it.copy(errorMessage = message) }
    }

    // --- SmartTube YouTube Actions ---

    private fun loadSearchHistory(): List<String> {
        val raw = ytPrefs.getString("search_history_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSearchHistory(items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        ytPrefs.edit().putString("search_history_json", arr.toString()).apply()
    }

    private fun recordSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val current = loadSearchHistory()
        val updated = buildList {
            add(trimmed)
            current
                .filterNot { it.equals(trimmed, ignoreCase = true) }
                .take(49)
                .forEach { add(it) }
        }
        saveSearchHistory(updated)
        _ytUi.update { it.copy(searchHistory = updated) }
    }

    fun deleteSearchHistoryItem(query: String) {
        val updated = loadSearchHistory().filterNot { it == query }
        saveSearchHistory(updated)
        _ytUi.update { it.copy(searchHistory = updated) }
    }

    fun clearSearchHistory() {
        saveSearchHistory(emptyList())
        _ytUi.update { it.copy(searchHistory = emptyList()) }
    }

    fun updateYouTubeQuery(query: String) {
        _ytUi.update { it.copy(query = query) }
    }

    fun selectYouTubeFeedTab(tab: YouTubeFeedTab) {
        viewModelScope.launch {
            _ytUi.update {
                it.copy(
                    selectedFeedTab = tab,
                    isSearchMode = false,
                    openedChannel = null,
                    currentPage = 1,
                    continuationToken = null,
                    isLoadingList = tab != YouTubeFeedTab.SEARCH_HISTORY && tab != YouTubeFeedTab.OFFLINE,
                    errorMessage = null
                )
            }
            when (tab) {
                YouTubeFeedTab.SEARCH_HISTORY -> {
                    _ytUi.update { it.copy(isLoadingList = false, searchHistory = loadSearchHistory()) }
                }
                YouTubeFeedTab.OFFLINE -> {
                    offlineVideoManager.refreshAll()
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            videos = offlineVideoManager.offlineVideos.value.map { item -> item.toYouTubeVideoItem() },
                            currentPage = 1,
                            continuationToken = null
                        )
                    }
                }
                YouTubeFeedTab.CHANNELS -> {
                    youTubeRepository.loadSubscribedChannels()
                        .onSuccess { list ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    channels = list,
                                    currentPage = 1,
                                    continuationToken = null
                                )
                            }
                        }
                        .onFailure { err ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    channels = emptyList(),
                                    errorMessage = formatNetworkError("โหลดรายชื่อช่องไม่สำเร็จ", err)
                                )
                            }
                        }
                }
                YouTubeFeedTab.PLAY_NEXT -> {
                    val activeYt = playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube
                    val queue = playerManager.playNextQueue.value
                        .filter { it.url.isNotBlank() && it.url != activeYt?.video?.url }
                    if (queue.isNotEmpty() || activeYt == null) {
                        _ytUi.update {
                            it.copy(
                                isLoadingList = false,
                                videos = queue,
                                currentPage = 1,
                                continuationToken = null
                            )
                        }
                    } else {
                        youTubeRepository.searchPaged(activeYt.video.title.take(40))
                            .onSuccess { paged ->
                                val filtered = paged.items.filter { it.url != activeYt.video.url && it.url.isNotBlank() }
                                playerManager.updateYouTubeRelatedVideos(activeYt.video.url, filtered)
                                _ytUi.update {
                                    it.copy(
                                        isLoadingList = false,
                                        videos = playerManager.playNextQueue.value,
                                        currentPage = 1,
                                        continuationToken = paged.continuationToken,
                                        continuationIsSearch = paged.continuationIsSearch
                                    )
                                }
                            }
                            .onFailure {
                                _ytUi.update { it.copy(isLoadingList = false, videos = emptyList()) }
                            }
                    }
                }
                YouTubeFeedTab.THIS_CHANNEL -> {
                    val activeYt = playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube
                    if (activeYt == null) {
                        _ytUi.update {
                            it.copy(
                                isLoadingList = false,
                                videos = emptyList(),
                                continuationToken = null
                            )
                        }
                    } else {
                        youTubeRepository.loadChannelVideosPaged(
                            channelId = activeYt.video.channelId,
                            channelTitle = activeYt.video.channelName
                        ).onSuccess { paged ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    videos = paged.items,
                                    currentPage = 1,
                                    continuationToken = paged.continuationToken,
                                    continuationIsSearch = paged.continuationIsSearch
                                )
                            }
                        }.onFailure { err ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    videos = emptyList(),
                                    errorMessage = formatNetworkError(
                                        "โหลดวิดีโอของช่อง ${activeYt.video.channelName} ไม่สำเร็จ",
                                        err
                                    )
                                )
                            }
                        }
                    }
                }
                else -> {
                    val subCategories = youTubeSubCategoriesForTab(tab)
                    val selectedId = _ytUi.value.selectedSubCategoryIds[tab]
                    val subCategory = subCategories.firstOrNull { it.id == selectedId } ?: subCategories.firstOrNull()
                    youTubeRepository.loadFeedPaged(tab, subCategory)
                        .onSuccess { paged ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    videos = paged.items,
                                    currentPage = 1,
                                    continuationToken = paged.continuationToken,
                                    continuationIsSearch = paged.continuationIsSearch
                                )
                            }
                        }
                        .onFailure { err ->
                            _ytUi.update {
                                it.copy(
                                    isLoadingList = false,
                                    videos = if (tab.requiresAuth) emptyList() else it.videos,
                                    errorMessage = formatNetworkError("โหลด${tab.label}ไม่สำเร็จ", err)
                                )
                            }
                        }
                }
            }
        }
    }

    fun selectYouTubeSubCategory(tab: YouTubeFeedTab, subCategory: YouTubeSubCategory) {
        viewModelScope.launch {
            _ytUi.update {
                it.copy(
                    selectedFeedTab = tab,
                    selectedSubCategoryIds = it.selectedSubCategoryIds + (tab to subCategory.id),
                    isSearchMode = false,
                    openedChannel = null,
                    currentPage = 1,
                    continuationToken = null,
                    isLoadingList = true,
                    errorMessage = null
                )
            }
            youTubeRepository.loadFeedPaged(tab, subCategory)
                .onSuccess { paged ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            videos = paged.items,
                            currentPage = 1,
                            continuationToken = paged.continuationToken,
                            continuationIsSearch = paged.continuationIsSearch
                        )
                    }
                }
                .onFailure { err ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            errorMessage = formatNetworkError("โหลด ${subCategory.label} ไม่สำเร็จ", err)
                        )
                    }
                }
        }
    }

    fun selectYouTubePage(page: Int) {
        if (page < 1) return
        _ytUi.update { state ->
            val count = if (!state.isSearchMode &&
                state.selectedFeedTab == YouTubeFeedTab.CHANNELS &&
                state.openedChannel == null
            ) {
                state.channels.size
            } else {
                state.videos.size
            }
            val totalPages = ((count + YouTubeUiState.PAGE_SIZE - 1) / YouTubeUiState.PAGE_SIZE).coerceAtLeast(1)
            if (page <= totalPages) state.copy(currentPage = page) else state
        }
    }

    fun loadNextYouTubePage() {
        val state = _ytUi.value
        val isChannelGrid = !state.isSearchMode &&
            state.selectedFeedTab == YouTubeFeedTab.CHANNELS &&
            state.openedChannel == null
        val itemCount = if (isChannelGrid) state.channels.size else state.videos.size
        val totalPages = ((itemCount + YouTubeUiState.PAGE_SIZE - 1) / YouTubeUiState.PAGE_SIZE).coerceAtLeast(1)

        if (state.currentPage < totalPages) {
            _ytUi.update { it.copy(currentPage = it.currentPage + 1) }
            return
        }

        val token = state.continuationToken ?: return
        if (isChannelGrid || state.isLoadingMore) return

        viewModelScope.launch {
            _ytUi.update { it.copy(isLoadingMore = true, errorMessage = null) }
            youTubeRepository.loadMore(token, state.continuationIsSearch)
                .onSuccess { paged ->
                    _ytUi.update { cur ->
                        val merged = (cur.videos + paged.items).distinctBy { it.url }
                        val newTotalPages = ((merged.size + YouTubeUiState.PAGE_SIZE - 1) / YouTubeUiState.PAGE_SIZE).coerceAtLeast(1)
                        cur.copy(
                            isLoadingMore = false,
                            videos = merged,
                            continuationToken = paged.continuationToken,
                            currentPage = if (newTotalPages > totalPages) totalPages + 1 else cur.currentPage
                        )
                    }
                }
                .onFailure { err ->
                    _ytUi.update {
                        it.copy(
                            isLoadingMore = false,
                            errorMessage = formatNetworkError("โหลดหน้าถัดไปไม่สำเร็จ", err)
                        )
                    }
                }
        }
    }

    fun openYouTubeChannel(channel: YouTubeChannelItem) {
        viewModelScope.launch {
            _ytUi.update {
                it.copy(
                    isSearchMode = false,
                    openedChannel = channel,
                    currentPage = 1,
                    continuationToken = null,
                    isLoadingList = true,
                    errorMessage = null
                )
            }
            youTubeRepository.loadChannelVideosPaged(channel.channelId, channel.title)
                .onSuccess { paged ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            videos = paged.items,
                            currentPage = 1,
                            continuationToken = paged.continuationToken,
                            continuationIsSearch = paged.continuationIsSearch
                        )
                    }
                }
                .onFailure { err ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            errorMessage = formatNetworkError("โหลดวิดีโอของช่อง ${channel.title} ไม่สำเร็จ", err)
                        )
                    }
                }
        }
    }

    fun closeYouTubeChannel() {
        _ytUi.update { it.copy(openedChannel = null, currentPage = 1, continuationToken = null, errorMessage = null) }
    }

    fun searchYouTube(customQuery: String? = null) {
        val q = (customQuery ?: _ytUi.value.query).trim()
        if (q.isEmpty()) return
        if (customQuery != null) {
            _ytUi.update { it.copy(query = customQuery) }
        }
        recordSearchHistory(q)
        viewModelScope.launch {
            _ytUi.update {
                it.copy(
                    isSearchMode = true,
                    openedChannel = null,
                    currentPage = 1,
                    continuationToken = null,
                    isLoadingList = true,
                    errorMessage = null
                )
            }
            youTubeRepository.searchPaged(q)
                .onSuccess { paged ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            videos = paged.items,
                            currentPage = 1,
                            continuationToken = paged.continuationToken,
                            continuationIsSearch = paged.continuationIsSearch
                        )
                    }
                }
                .onFailure { err ->
                    _ytUi.update {
                        it.copy(
                            isLoadingList = false,
                            errorMessage = formatNetworkError("ค้นหา YouTube ไม่สำเร็จ", err)
                        )
                    }
                }
        }
    }

    private val recentPlayedYouTubeUrls = ArrayDeque<String>()
    private val youTubeBackStack = ArrayDeque<YouTubeVideoItem>()
    private val youTubeForwardStack = ArrayDeque<YouTubeVideoItem>()
    private var currentPlayingYouTubeItem: YouTubeVideoItem? = null

    private fun recordPlayedUrl(url: String) {
        if (url.isBlank()) return
        recentPlayedYouTubeUrls.remove(url)
        recentPlayedYouTubeUrls.addLast(url)
        while (recentPlayedYouTubeUrls.size > 12) {
            recentPlayedYouTubeUrls.removeFirst()
        }
    }

    fun playPreviousYouTubeVideo() {
        val current = currentPlayingYouTubeItem
            ?: (playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube)?.video
        if (youTubeBackStack.isNotEmpty()) {
            val prev = youTubeBackStack.removeLast()
            if (current != null && current.url != prev.url) {
                youTubeForwardStack.addLast(current)
                while (youTubeForwardStack.size > 20) {
                    youTubeForwardStack.removeFirst()
                }
            }
            playYouTubeVideoInternal(prev, pushHistory = false)
            return
        }

        val currentUrl = current?.url
        val historyCandidate = youTubeRepository.loadLocalWatchHistory()
            .firstOrNull { it.url.isNotBlank() && it.url != currentUrl }
        if (historyCandidate != null) {
            if (current != null && current.url != historyCandidate.url) {
                youTubeForwardStack.addLast(current)
            }
            playYouTubeVideoInternal(historyCandidate, pushHistory = false)
            return
        }

        playerManager.player.seekTo(0L)
    }

    fun playNextYouTubeVideo() {
        val current = currentPlayingYouTubeItem
            ?: (playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube)?.video
        if (youTubeForwardStack.isNotEmpty()) {
            val next = youTubeForwardStack.removeLast()
            if (current != null && current.url != next.url) {
                youTubeBackStack.addLast(current)
                while (youTubeBackStack.size > 25) {
                    youTubeBackStack.removeFirst()
                }
            }
            playYouTubeVideoInternal(next, pushHistory = false)
            return
        }
        val curUrl = current?.url.orEmpty()
        playNextRandomYouTubeVideo(curUrl)
    }

    private fun playNextRandomYouTubeVideo(endedVideoUrl: String) {
        recordPlayedUrl(endedVideoUrl)
        val activeYt = playerManager.uiState.value.activeMedia as? com.jaecoo.media.data.ActiveMedia.YouTube
        val endedVideo = currentPlayingYouTubeItem?.takeIf { it.url == endedVideoUrl } ?: activeYt?.video
        val queuedNext = playerManager.consumeNextFromPlayNextQueue(endedVideoUrl, endedVideo)
        if (queuedNext != null) {
            playYouTubeVideo(queuedNext)
            return
        }

        val related = activeYt?.relatedVideos.orEmpty().filter { it.url != endedVideoUrl && it.url.isNotBlank() }

        // 1. Ordered fallback from related videos if not in queue
        if (related.isNotEmpty()) {
            playYouTubeVideo(related.first())
            return
        }

        // 2. Fallback: current visible YouTube video list (ordered wrap-around when REPEAT_ALL, else fresh/random)
        val allList = _ytUi.value.videos.filter { it.url.isNotBlank() }
        if (allList.isNotEmpty()) {
            if (playerManager.uiState.value.youtubeRepeatMode == com.jaecoo.media.player.YouTubeRepeatMode.REPEAT_ALL) {
                val curIdx = allList.indexOfFirst { it.url == endedVideoUrl }
                val nextItem = if (curIdx >= 0) allList[(curIdx + 1) % allList.size] else allList.first()
                playYouTubeVideo(nextItem)
                return
            }
            val listCandidates = allList.filter { it.url != endedVideoUrl }
            if (listCandidates.isNotEmpty()) {
                val fresh = listCandidates.filterNot { recentPlayedYouTubeUrls.contains(it.url) }
                val pool = if (fresh.isNotEmpty()) fresh else listCandidates
                playYouTubeVideo(pool.random())
                return
            }
        }

        // 3. Final fallback: search by current video title or load HOME feed
        viewModelScope.launch {
            val query = activeYt?.video?.title?.take(40).orEmpty()
            val searched = if (query.isNotBlank()) {
                youTubeRepository.search(query).getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val searchCandidates = searched.filter { it.url != endedVideoUrl && it.url.isNotBlank() }
            if (searchCandidates.isNotEmpty()) {
                playYouTubeVideo(searchCandidates.take(8).random())
                return@launch
            }
            youTubeRepository.loadFeed(YouTubeFeedTab.HOME).onSuccess { feed ->
                _ytUi.update { it.copy(videos = feed) }
                val fallback = feed.filter { it.url != endedVideoUrl && it.url.isNotBlank() }
                if (fallback.isNotEmpty()) {
                    playYouTubeVideo(fallback.random())
                }
            }
        }
    }

    fun playYouTubeVideo(video: YouTubeVideoItem, startFromBeginning: Boolean = false) {
        playYouTubeVideoInternal(video, pushHistory = true, startFromBeginning = startFromBeginning)
    }

    fun playOfflineVideo(entry: OfflineVideoItem, startFromBeginning: Boolean = false) {
        val video = entry.toYouTubeVideoItem()
        val prev = currentPlayingYouTubeItem
        if (prev != null && prev.url != video.url) {
            youTubeBackStack.addLast(prev)
            while (youTubeBackStack.size > 25) {
                youTubeBackStack.removeFirst()
            }
        }
        youTubeForwardStack.clear()
        currentPlayingYouTubeItem = video
        recordPlayedUrl(video.url)
        val resumePos = if (startFromBeginning) 0L else youTubeRepository.getResumePositionMs(video.url)
        val offlineOthers = offlineVideoManager.offlineVideos.value
            .filter { it.videoId != entry.videoId }
            .map { it.toYouTubeVideoItem() }
        playerManager.playYouTube(
            video = video,
            options = listOf(
                com.jaecoo.media.data.YouTubeStreamOption(
                    label = "${entry.qualityLabel} (Offline)",
                    height = 720,
                    videoUrl = "file://${entry.filePath}",
                    audioUrl = null,
                    isHls = false
                )
            ),
            relatedVideos = offlineOthers,
            initialSeekPositionMs = resumePos,
            isOffline = true
        )
    }

    fun downloadVideoForOffline(video: YouTubeVideoItem) {
        offlineVideoManager.startDownload(
            video = video,
            onError = { msg ->
                _ytUi.update { it.copy(errorMessage = msg) }
            }
        )
    }

    fun cancelOfflineDownload(videoId: String) {
        offlineVideoManager.cancelDownload(videoId)
    }

    fun deleteOfflineVideo(videoId: String) {
        offlineVideoManager.deleteOfflineVideo(videoId)
    }

    fun deleteAllOfflineVideos() {
        offlineVideoManager.deleteAllOfflineVideos()
    }

    fun addToPlayNextQueue(video: YouTubeVideoItem) {
        val pos = playerManager.addToPlayNextQueue(video)
        val msg = when {
            pos > 0 -> "เพิ่ม \"${video.title}\" เข้าคิวเล่นต่อ (#$pos) แล้ว"
            pos == 0 -> "คลิปนี้กำลังเล่นอยู่แล้ว"
            else -> null
        }
        if (msg != null) {
            _ytUi.update { it.copy(statusMessage = msg, errorMessage = null) }
        }
    }

    fun movePlayNextItem(index: Int, delta: Int) {
        playerManager.movePlayNextItem(index, delta)
    }

    fun movePlayNextToFirst(index: Int) {
        playerManager.movePlayNextToFirst(index)
    }

    fun removeFromPlayNextQueue(index: Int, url: String) {
        playerManager.removeFromPlayNextQueue(index, url)
    }

    fun clearPlayNextQueue() {
        playerManager.clearPlayNextQueue(keepAutoRelated = false)
    }

    fun dismissYouTubeStatusBanner() {
        _ytUi.update { it.copy(statusMessage = null) }
    }

    private fun playYouTubeVideoInternal(
        video: YouTubeVideoItem,
        pushHistory: Boolean,
        startFromBeginning: Boolean = false
    ) {
        if (pushHistory) {
            val prev = currentPlayingYouTubeItem
            if (prev != null && prev.url != video.url) {
                youTubeBackStack.addLast(prev)
                while (youTubeBackStack.size > 25) {
                    youTubeBackStack.removeFirst()
                }
            }
            youTubeForwardStack.clear()
        }
        currentPlayingYouTubeItem = video
        recordPlayedUrl(video.url)
        val resumePos = if (video.isLive || startFromBeginning) 0L else youTubeRepository.getResumePositionMs(video.url)
        val existingOffline = if (!video.isLive) offlineVideoManager.getOfflineVideoByUrl(video.url) else null
        if (existingOffline != null && !_ytUi.value.isSearchMode && _ytUi.value.selectedFeedTab == YouTubeFeedTab.OFFLINE) {
            playOfflineVideo(existingOffline, startFromBeginning = startFromBeginning)
            return
        }

        val previousVideos = _ytUi.value.videos.filter { it.url != video.url && it.url.isNotBlank() }
        // Switch automatically to Play Next tab whenever a video is clicked/played
        _ytUi.update {
            it.copy(
                selectedFeedTab = YouTubeFeedTab.PLAY_NEXT,
                isSearchMode = false,
                openedChannel = null,
                currentPage = 1,
                continuationToken = null,
                isExtractingStream = true,
                errorMessage = null
            )
        }
        playExtractJob?.cancel()
        playExtractJob = viewModelScope.launch {
            youTubeRepository.extractStreams(
                videoUrl = video.url,
                preferredStartHeight = preferredStartHeightForMode(),
                isLiveHint = video.isLive
            )
                .onSuccess { extracted ->
                    val mergedVideo = if (extracted.video.channelId.isBlank() && video.channelId.isNotBlank()) {
                        extracted.video.copy(channelId = video.channelId)
                    } else {
                        extracted.video
                    }
                    val upNext = extracted.relatedVideos
                        .filter { it.url != mergedVideo.url && it.url.isNotBlank() }
                        .ifEmpty { previousVideos }

                    _ytUi.update { cur ->
                        if (cur.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT && !cur.isSearchMode) {
                            cur.copy(
                                isExtractingStream = false,
                                isLoadingList = false,
                                videos = playerManager.playNextQueue.value.ifEmpty { upNext },
                                currentPage = 1,
                                continuationToken = null
                            )
                        } else {
                            cur.copy(isExtractingStream = false)
                        }
                    }
                    playerManager.playYouTube(
                        video = mergedVideo,
                        options = extracted.options,
                        audioTracks = extracted.audioTracks,
                        selectedAudioIndex = extracted.selectedAudioIndex,
                        relatedVideos = upNext,
                        preferredHeight = 720,
                        initialSeekPositionMs = resumePos,
                        tracking = extracted.tracking,
                        sourceClient = extracted.sourceClient
                    )
                    if (extracted.relatedVideos.isEmpty()) {
                        launch {
                            val fetched = youTubeRepository.loadRelatedVideos(mergedVideo.url)
                            if (fetched.isNotEmpty()) {
                                playerManager.updateYouTubeRelatedVideos(mergedVideo.url, fetched)
                                _ytUi.update { cur ->
                                    val activeUrl = (playerManager.uiState.value.activeMedia as? ActiveMedia.YouTube)?.video?.url
                                    if (activeUrl == mergedVideo.url &&
                                        cur.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT &&
                                        !cur.isSearchMode
                                    ) {
                                        cur.copy(videos = playerManager.playNextQueue.value)
                                    } else {
                                        cur
                                    }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    if (existingOffline != null) {
                        _ytUi.update { it.copy(isExtractingStream = false, errorMessage = null) }
                        playOfflineVideo(existingOffline, startFromBeginning = startFromBeginning)
                    } else {
                        _ytUi.update {
                            it.copy(
                                isExtractingStream = false,
                                errorMessage = formatNetworkError("ไม่สามารถดึงวิดีโอได้", err)
                            )
                        }
                    }
                }
        }
    }

    fun startGoogleDeviceLogin() {
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            val result = authManager.startAndPollDeviceLogin()
            if (result.isSuccess) {
                selectYouTubeFeedTab(_ytUi.value.selectedFeedTab)
            }
        }
    }

    fun cancelGoogleLogin() {
        loginJob?.cancel()
        authManager.cancelLogin()
    }

    fun signOutGoogle() {
        loginJob?.cancel()
        authManager.signOut()
        selectYouTubeFeedTab(YouTubeFeedTab.HOME)
    }

    private fun formatNetworkError(prefix: String, err: Throwable): String {
        return when (err) {
            is java.net.UnknownHostException ->
                "ไม่มีอินเทอร์เน็ต กรุณาเชื่อมต่อ Wi-Fi / Hotspot บนรถก่อนใช้งาน YouTube"
            else -> "$prefix: ${err.message ?: "โปรดลองใหม่"}"
        }
    }

    // --- App Updater Actions ---

    fun updateUpdaterUrl(url: String) {
        _updaterUi.update { it.copy(urlInput = url) }
    }

    fun checkForUpdate() {
        val url = _updaterUi.value.urlInput.trim()
        viewModelScope.launch {
            _updaterUi.update {
                it.copy(
                    isChecking = true,
                    errorMessage = null,
                    statusMessage = null,
                    updateInfo = null,
                    downloadedApk = null
                )
            }
            appUpdater.checkForUpdate(url)
                .onSuccess { info ->
                    _updaterUi.update {
                        it.copy(
                            isChecking = false,
                            updateInfo = info,
                            statusMessage = if (info.isNewer) {
                                "พบเวอร์ชันพร้อมติดตั้ง: ${info.versionName}"
                            } else {
                                "คุณใช้งานเวอร์ชันล่าสุดแล้ว (${info.versionName})"
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _updaterUi.update {
                        it.copy(
                            isChecking = false,
                            errorMessage = err.message ?: "ตรวจสอบอัปเดตไม่สำเร็จ"
                        )
                    }
                }
        }
    }

    fun downloadAndInstallUpdate(onReadyToInstall: (File) -> Unit) {
        val apkUrl = _updaterUi.value.updateInfo?.apkUrl ?: return
        viewModelScope.launch {
            _updaterUi.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0,
                    errorMessage = null,
                    statusMessage = "กำลังดาวน์โหลดไฟล์อัปเดต..."
                )
            }
            appUpdater.downloadApk(apkUrl) { pct ->
                _updaterUi.update { it.copy(downloadProgress = pct) }
            }.onSuccess { apkFile ->
                _updaterUi.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 100,
                        downloadedApk = apkFile,
                        statusMessage = "ดาวน์โหลดเสร็จแล้ว กำลังเปิดตัวติดตั้ง..."
                    )
                }
                onReadyToInstall(apkFile)
            }.onFailure { err ->
                _updaterUi.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = err.message ?: "ดาวน์โหลด APK ไม่สำเร็จ"
                    )
                }
            }
        }
    }

    fun launchInstaller(apkFile: File) {
        viewModelScope.launch {
            if (dhizukuAppManager.refreshStatus() == DhizukuStatus.READY) {
                _updaterUi.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = "กำลังติดตั้งอัปเดตเงียบผ่าน Dhizuku (Device Owner)..."
                    )
                }
                val dhizukuRes = dhizukuAppManager.installApk(
                    apkFile = apkFile,
                    refreshLauncherAfterUpdate = _updaterUi.value.refreshLauncherAfterUpdate
                )
                if (dhizukuRes.isSuccess) {
                    _updaterUi.update { it.copy(statusMessage = "ติดตั้งสำเร็จ! กำลังเปิดแอปใหม่...") }
                    return@launch
                } else {
                    val errMsg = dhizukuRes.exceptionOrNull()?.message.orEmpty()
                    if (errMsg.isNotBlank()) {
                        _updaterUi.update {
                            it.copy(errorMessage = "ติดตั้งผ่าน Dhizuku ไม่สำเร็จ: $errMsg", statusMessage = null)
                        }
                        return@launch
                    }
                }
            }

            appUpdater.launchInstaller(apkFile)
                .onSuccess { msg ->
                    _updaterUi.update { it.copy(statusMessage = msg, errorMessage = null) }
                }
                .onFailure { err ->
                    _updaterUi.update {
                        it.copy(errorMessage = "ไม่สามารถเปิดตัวติดตั้งได้: ${err.message}")
                    }
                }
        }
    }

    fun setRefreshLauncherAfterUpdate(enable: Boolean) {
        _updaterUi.update { it.copy(refreshLauncherAfterUpdate = enable) }
    }

    fun reportInstallError(message: String) {
        _updaterUi.update {
            it.copy(errorMessage = message, statusMessage = null)
        }
    }

    fun refreshHomeLauncher() {
        viewModelScope.launch {
            _appManagerUi.update { it.copy(errorMessage = null, statusMessage = null) }
            dhizukuAppManager.refreshHomeLauncher()
                .onSuccess { msg ->
                    _appManagerUi.update { it.copy(statusMessage = msg) }
                    _updaterUi.update { it.copy(errorMessage = null, statusMessage = msg) }
                }
                .onFailure { err ->
                    val msg = err.message ?: "รีเฟรชหน้า Home ไม่สำเร็จ"
                    _appManagerUi.update { it.copy(errorMessage = msg) }
                    _updaterUi.update { it.copy(errorMessage = msg) }
                }
        }
    }

    fun rebootDeviceAsOwner() {
        dhizukuAppManager.rebootDeviceAsOwner()
            .onSuccess { msg ->
                _updaterUi.update { it.copy(errorMessage = null, statusMessage = msg) }
            }
            .onFailure { err ->
                _updaterUi.update {
                    it.copy(errorMessage = err.message ?: "สั่งรีสตาร์ทจอรถไม่สำเร็จ")
                }
            }
    }

    // --- Radio Actions ---

    fun updateRadioSearch(query: String) {
        _radioUi.update { it.copy(searchQuery = query) }
    }

    fun selectRadioCategory(category: String) {
        _radioUi.update { it.copy(selectedCategory = category) }
    }

    fun toggleRadioFavorite(stationId: String) {
        radioRepository.toggleFavorite(stationId)
    }

    fun playRadioStation(station: RadioStation) {
        playerManager.playRadio(station)
    }

    fun refreshRadioStations() {
        viewModelScope.launch {
            _radioUi.update { it.copy(isRefreshing = true, errorMessage = null, statusMessage = null) }
            radioRepository.refreshFromOnline()
                .onSuccess { count ->
                    _radioUi.update {
                        it.copy(
                            isRefreshing = false,
                            statusMessage = "อัปเดตสถานีวิทยุออนไลน์แล้ว ($count สถานี)"
                        )
                    }
                }
                .onFailure { err ->
                    _radioUi.update {
                        it.copy(
                            isRefreshing = false,
                            errorMessage = formatNetworkError("อัปเดตสถานีวิทยุไม่สำเร็จ", err)
                        )
                    }
                }
        }
    }

    fun dismissRadioBanner() {
        _radioUi.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun saveDownloadedApkToDownloads(apkFile: File) {
        viewModelScope.launch {
            val ver = _updaterUi.value.updateInfo?.versionName ?: "update"
            val name = "JaecooMedia-v$ver.apk"
            appUpdater.saveToDownloads(apkFile, name)
                .onSuccess { msg ->
                    _updaterUi.update { it.copy(statusMessage = msg, errorMessage = null) }
                }
                .onFailure { err ->
                    _updaterUi.update {
                        it.copy(errorMessage = "บันทึกไฟล์ไม่สำเร็จ: ${err.message}")
                    }
                }
        }
    }

    // --- Dhizuku Home App Hide/Show Actions ---

    fun refreshDhizukuAndApps() {
        dhizukuAppManager.refreshStatus()
        viewModelScope.launch {
            _appManagerUi.update { it.copy(isLoading = true) }
            val apps = dhizukuAppManager.loadInstalledApps()
            _appManagerUi.update { it.copy(isLoading = false, apps = apps) }
        }
    }

    fun requestDhizukuPermission() {
        dhizukuAppManager.requestPermission()
    }

    fun openDhizukuApp(): Boolean {
        return dhizukuAppManager.openDhizukuApp()
    }

    fun openUsageAccessSettings(): Boolean {
        return dhizukuAppManager.openUsageAccessSettings()
    }

    fun updateAppSearch(query: String) {
        _appManagerUi.update { it.copy(searchQuery = query) }
    }

    fun updateAppFilter(mode: AppFilterMode) {
        _appManagerUi.update { it.copy(filterMode = mode) }
    }

    fun toggleAppVisibility(appItem: ManagedAppItem, makeVisible: Boolean) {
        viewModelScope.launch {
            _appManagerUi.update {
                it.copy(
                    togglingPackage = appItem.packageName,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            dhizukuAppManager.setPackageVisible(appItem.packageName, makeVisible)
                .onSuccess {
                    val refreshed = dhizukuAppManager.loadInstalledApps()
                    val msg = if (makeVisible) {
                        "แสดงไอคอน \"${appItem.label}\" บนหน้า Home แล้ว"
                    } else {
                        "ซ่อนไอคอน \"${appItem.label}\" จากหน้า Home แล้ว"
                    }
                    _appManagerUi.update {
                        it.copy(
                            togglingPackage = null,
                            apps = refreshed,
                            statusMessage = msg
                        )
                    }
                }
                .onFailure { err ->
                    _appManagerUi.update {
                        it.copy(
                            togglingPackage = null,
                            errorMessage = err.message ?: "เปลี่ยนสถานะแอปไม่สำเร็จ"
                        )
                    }
                }
        }
    }

    fun forceStopApp(appItem: ManagedAppItem) {
        viewModelScope.launch {
            _appManagerUi.update {
                it.copy(
                    togglingPackage = appItem.packageName,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            dhizukuAppManager.stopPackage(appItem.packageName)
                .onSuccess {
                    val refreshed = dhizukuAppManager.loadInstalledApps()
                    _appManagerUi.update {
                        it.copy(
                            togglingPackage = null,
                            apps = refreshed,
                            statusMessage = "บังคับหยุดแอป \"${appItem.label}\" แล้ว"
                        )
                    }
                }
                .onFailure { err ->
                    _appManagerUi.update {
                        it.copy(
                            togglingPackage = null,
                            errorMessage = err.message ?: "หยุดแอปไม่สำเร็จ"
                        )
                    }
                }
        }
    }

    fun dismissAppManagerBanner() {
        _appManagerUi.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    // --- Web Remote Actions ---

    fun toggleWebRemote(enable: Boolean) {
        if (enable) {
            webRemoteServer.start()
        } else {
            webRemoteServer.stop()
        }
    }

    fun refreshWebRemote() {
        webRemoteServer.refreshAddresses()
    }

    // --- Audio Gain & Car System Volume Actions ---

    fun setAudioGainDb(gainDb: Int) {
        playerManager.setAudioGainDb(gainDb)
    }

    fun setSystemVolumePercent(percent: Int) {
        playerManager.setSystemVolumePercent(percent)
    }

    fun stepSystemVolume(deltaPercent: Int) {
        playerManager.stepSystemVolumePercent(deltaPercent)
    }

    fun refreshSystemVolume() {
        playerManager.refreshSystemVolumeState()
    }

    fun setAutoSystemVolume(enabled: Boolean, targetPercent: Int? = null) {
        playerManager.setAutoSystemVolume(enabled, targetPercent)
    }

    fun setYouTubeStartQualityMode(mode: YouTubeStartQualityMode) {
        playerManager.setYouTubeStartQualityMode(mode)
    }

    // --- Service Center (Backup / Clean / Restore) Actions ---

    fun refreshServiceCenter() {
        viewModelScope.launch {
            dhizukuAppManager.refreshStatus()
            serviceCenterManager.refreshSummary()
        }
    }

    fun createServiceBackup(selectedPackages: Set<String>? = null) {
        viewModelScope.launch {
            serviceCenterManager.createBackupZip(selectedPackages = selectedPackages, exportToDownloads = true)
        }
    }

    fun prepareForServiceCenter(
        mode: ServiceCleanMode,
        autoBackupFirst: Boolean,
        selectedPackages: Set<String>? = null
    ) {
        viewModelScope.launch {
            serviceCenterManager.prepareForServiceCenter(mode, autoBackupFirst, selectedPackages)
            refreshDhizukuAndApps()
        }
    }

    fun resetCarToFactoryStock(
        autoBackupFirst: Boolean,
        selectedPackages: Set<String>? = null
    ) {
        viewModelScope.launch {
            serviceCenterManager.resetCarToFactoryStock(
                autoBackupFirst = autoBackupFirst,
                selectedPackages = selectedPackages,
                promptSelfDeleteOnDevice = true
            )
            refreshDhizukuAndApps()
        }
    }

    fun restoreHiddenFromService() {
        viewModelScope.launch {
            serviceCenterManager.restoreHiddenAppsAfterService()
            refreshDhizukuAndApps()
        }
    }

    fun restoreServiceFromLatestBackup() {
        viewModelScope.launch {
            val latest = serviceCenterManager.getLatestBackupFile()
            if (latest == null) {
                serviceCenterManager.refreshSummary()
                return@launch
            }
            serviceCenterManager.restoreFromBackupZip(latest)
            refreshDhizukuAndApps()
        }
    }

    fun dismissServiceBanner() {
        serviceCenterManager.dismissBanner()
    }

    // --- Wi-Fi Control Actions ---

    fun refreshWifiStatus() {
        viewModelScope.launch {
            wifiControlManager.refreshStatus()
        }
    }

    fun toggleWifi(enable: Boolean) {
        viewModelScope.launch {
            wifiControlManager.toggleWifi(enable)
        }
    }

    fun scanWifiNetworks() {
        viewModelScope.launch {
            wifiControlManager.scanNetworks()
        }
    }

    fun connectWifiNetwork(ssid: String, security: String, password: String) {
        viewModelScope.launch {
            wifiControlManager.connectToNetwork(ssid, security, password)
        }
    }

    fun setAutoEnableWifiOnStart(enabled: Boolean) {
        wifiControlManager.setAutoEnableWifiOnStart(enabled)
    }

    fun setAutoConnectPreferredWifi(enabled: Boolean) {
        wifiControlManager.setAutoConnectPreferred(enabled)
    }

    fun setAutoPromptWifiIfStopped(enabled: Boolean) {
        wifiControlManager.setAutoPromptWifiIfStopped(enabled)
    }

    fun checkAndPromptWifiOnColdBoot(): Boolean {
        return wifiControlManager.checkAndPromptWifiIfNeeded()
    }

    fun consumeWifiPromptFlag() {
        wifiControlManager.consumeWifiPromptFlag()
    }

    fun savePreferredWifi(ssid: String, security: String, password: String) {
        wifiControlManager.savePreferredNetwork(ssid, security, password)
    }

    fun openSystemWifiSettings() {
        wifiControlManager.openSystemWifiSettings()
    }

    fun dismissWifiBanner() {
        wifiControlManager.dismissBanner()
    }

    // --- Premium & JaecooGMaps Delivery Actions ---

    fun loginPremium(email: String, password: String) {
        viewModelScope.launch {
            premiumManager.login(email, password)
        }
    }

    fun verifyPremiumSession() {
        viewModelScope.launch {
            premiumManager.verifySession()
        }
    }

    fun requestPremiumPasswordReset(email: String) {
        viewModelScope.launch {
            premiumManager.requestPasswordReset(email)
        }
    }

    fun confirmPremiumPasswordReset(email: String, code: String, newPassword: String) {
        viewModelScope.launch {
            premiumManager.confirmPasswordReset(email, code, newPassword)
        }
    }

    fun downloadAndInstallGmaps() {
        viewModelScope.launch {
            premiumManager.downloadAndInstallGmaps()
        }
    }

    fun openInstalledGmaps() {
        premiumManager.openInstalledGmaps()
    }

    fun updatePremiumServerUrl(url: String) {
        premiumManager.updateServerUrl(url)
    }

    fun logoutPremium() {
        premiumManager.logout()
    }

    fun refreshPremiumInstalled() {
        premiumManager.refreshInstalledStatus()
    }

    fun dismissPremiumBanner() {
        premiumManager.clearBanner()
    }
}
