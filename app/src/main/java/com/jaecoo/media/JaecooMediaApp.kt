package com.jaecoo.media

import android.app.Application
import com.jaecoo.media.data.AppUpdater
import com.jaecoo.media.data.DownloaderImpl
import com.jaecoo.media.data.M3uRepository
import com.jaecoo.media.data.OfflineVideoManager
import com.jaecoo.media.data.RadioRepository
import com.jaecoo.media.data.ServiceCenterManager
import com.jaecoo.media.data.SmartTubeAuthManager
import com.jaecoo.media.data.WifiControlManager
import com.jaecoo.media.data.YouTubeRepository
import com.jaecoo.media.dhizuku.DhizukuAppManager
import com.jaecoo.media.player.PlayerManager
import com.jaecoo.media.player.YouTubeWatchEvent
import com.jaecoo.media.premium.PremiumManager
import com.jaecoo.media.remote.WebRemoteServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization

class JaecooMediaApp : Application() {

    lateinit var playerManager: PlayerManager
        private set

    lateinit var m3uRepository: M3uRepository
        private set

    lateinit var radioRepository: RadioRepository
        private set

    lateinit var smartTubeAuthManager: SmartTubeAuthManager
        private set

    lateinit var youTubeRepository: YouTubeRepository
        private set

    lateinit var offlineVideoManager: OfflineVideoManager
        private set

    lateinit var appUpdater: AppUpdater
        private set

    lateinit var dhizukuAppManager: DhizukuAppManager
        private set

    lateinit var wifiControlManager: WifiControlManager
        private set

    lateinit var serviceCenterManager: ServiceCenterManager
        private set

    lateinit var webRemoteServer: WebRemoteServer
        private set

    lateinit var premiumManager: PremiumManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.jaecoo.media.data.OtaPostUpdateHelper.resetRefreshAliasIfNeeded(this)
        NewPipe.init(DownloaderImpl.getInstance(), Localization("th", "TH"))
        playerManager = PlayerManager(this)
        m3uRepository = M3uRepository(this)
        radioRepository = RadioRepository(this)
        smartTubeAuthManager = SmartTubeAuthManager(this)
        youTubeRepository = YouTubeRepository(this, smartTubeAuthManager)
        offlineVideoManager = OfflineVideoManager(this, youTubeRepository)
        appUpdater = AppUpdater(this)
        dhizukuAppManager = DhizukuAppManager(this)
        premiumManager = PremiumManager(this, appUpdater, dhizukuAppManager)
        wifiControlManager = WifiControlManager(this, dhizukuAppManager)
        serviceCenterManager = ServiceCenterManager(
            context = this,
            dhizukuAppManager = dhizukuAppManager,
            m3uRepository = m3uRepository,
            radioRepository = radioRepository
        )
        webRemoteServer = WebRemoteServer(
            context = this,
            playerManager = playerManager,
            m3uRepository = m3uRepository,
            radioRepository = radioRepository,
            youTubeRepository = youTubeRepository,
            offlineVideoManager = offlineVideoManager,
            authManager = smartTubeAuthManager,
            serviceCenterManager = serviceCenterManager,
            appUpdater = appUpdater,
            dhizukuAppManager = dhizukuAppManager
        )
        webRemoteServer.start()

        appScope.launch {
            var currentTrackingUrl: String? = null
            var currentTracking: com.jaecoo.media.data.YouTubePlaybackTracking? = null
            playerManager.youTubeWatchEvents.collect { ev ->
                when (ev) {
                    is YouTubeWatchEvent.Started -> {
                        youTubeRepository.recordLocalWatchHistory(ev.video)
                        val resolved = youTubeRepository.ensurePlaybackTracking(ev.video.url, ev.tracking)
                        currentTrackingUrl = ev.video.url
                        currentTracking = resolved
                        if (resolved != null) {
                            youTubeRepository.sendPlaybackPing(resolved)
                        }
                    }
                    is YouTubeWatchEvent.Progress -> {
                        val resolved = ev.tracking
                            ?: if (currentTrackingUrl == ev.video.url) currentTracking else null
                        if (resolved != null) {
                            youTubeRepository.sendWatchtimePing(
                                tracking = resolved,
                                startSec = ev.startSec,
                                endSec = ev.endSec,
                                state = ev.state,
                                isFinal = ev.isFinal
                            )
                        }
                    }
                    is YouTubeWatchEvent.PositionSnapshot -> {
                        youTubeRepository.saveWatchProgress(
                            videoUrl = ev.video.url,
                            positionMs = ev.positionMs,
                            durationMs = ev.durationMs,
                            isLive = ev.video.isLive
                        )
                    }
                }
            }
        }
    }
}
