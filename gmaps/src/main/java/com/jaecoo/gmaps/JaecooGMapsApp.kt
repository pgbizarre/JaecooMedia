package com.jaecoo.gmaps

import android.app.Application
import com.jaecoo.gmaps.music.DownloaderImpl
import com.jaecoo.gmaps.music.MusicPlayerManager
import com.jaecoo.gmaps.music.SmartTubeAuthManager
import com.jaecoo.gmaps.music.YouTubeMusicRepository
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization

class JaecooGMapsApp : Application() {

    lateinit var authManager: SmartTubeAuthManager
        private set

    lateinit var musicRepository: YouTubeMusicRepository
        private set

    lateinit var musicPlayerManager: MusicPlayerManager
        private set

    lateinit var premiumLicenseManager: PremiumLicenseManager
        private set

    override fun onCreate() {
        super.onCreate()
        NewPipe.init(DownloaderImpl.getInstance(), Localization("th", "TH"))
        authManager = SmartTubeAuthManager(this)
        musicRepository = YouTubeMusicRepository(this, authManager)
        musicPlayerManager = MusicPlayerManager(this, musicRepository)
        premiumLicenseManager = PremiumLicenseManager(this)
    }
}
