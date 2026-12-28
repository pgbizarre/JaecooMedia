package com.jaecoo.media.data

data class M3uChannel(
    val id: String,
    val name: String,
    val url: String,
    val group: String = "ทั่วไป",
    val logoUrl: String? = null,
    val isFavorite: Boolean = false
)

data class M3uProfile(
    val id: String,
    val name: String,
    val location: String,
    val isLocalFile: Boolean,
    val channels: List<M3uChannel> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class PlayerDisplayMode {
    NORMAL,
    MINI
}

enum class YouTubeFeedTab(
    val label: String,
    val browseId: String,
    val requiresAuth: Boolean = false
) {
    HOME("หน้าแรก", "default"),
    MUSIC("เพลง", "FEtopics_music"),
    NEWS("ข่าว", "FEtopics_news"),
    KIDS("Kids", "FEtopics_kids"),
    GAMING("เกม", "FEtopics_gaming"),
    LIVE("ไลฟ์สด", "FEtopics_live"),
    SUBSCRIPTIONS("ติดตาม", "FEsubscriptions", requiresAuth = true),
    CHANNELS("ช่อง", "FEchannels", requiresAuth = true),
    HISTORY("ประวัติ", "FEhistory", requiresAuth = false),
    PLAY_NEXT("Play Next", "play_next"),
    THIS_CHANNEL("This Channel", "this_channel"),
    OFFLINE("Offline VDO", "offline", requiresAuth = false),
    SEARCH_HISTORY("Search History", "search_history")
}

enum class YouTubeSubFilterMode {
    DEFAULT_FEED,
    SEARCH_QUERY,
    SUB_TODAY,
    SUB_LIVE,
    SUB_LONG,
    SUB_SHORTS
}

data class YouTubeSubCategory(
    val id: String,
    val label: String,
    val mode: YouTubeSubFilterMode = YouTubeSubFilterMode.SEARCH_QUERY,
    val query: String? = null
)

fun youTubeSubCategoriesForTab(tab: YouTubeFeedTab): List<YouTubeSubCategory> {
    return when (tab) {
        YouTubeFeedTab.HOME -> listOf(
            YouTubeSubCategory("home_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("home_music", "เพลงฮิต", query = "เพลงฮิต 2026 ยอดนิยม"),
            YouTubeSubCategory("home_news", "ข่าววันนี้", query = "ข่าววันนี้ ล่าสุด ประเทศไทย"),
            YouTubeSubCategory("home_kids", "เด็ก", query = "การ์ตูนเด็ก เพลงเด็ก พากย์ไทย"),
            YouTubeSubCategory("home_car", "รถยนต์ / EV", query = "รีวิวรถยนต์ EV ไทย ล่าสุด"),
            YouTubeSubCategory("home_variety", "วาไรตี้ / ท่องเที่ยว", query = "รายการวาไรตี้ ท่องเที่ยว ไทย")
        )
        YouTubeFeedTab.MUSIC -> listOf(
            YouTubeSubCategory("music_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("music_kids", "เด็ก", query = "เพลงเด็ก การ์ตูน"),
            YouTubeSubCategory("music_pop", "Pop", query = "เพลง Pop ฮิต ยอดนิยม"),
            YouTubeSubCategory("music_rock", "Rock", query = "เพลง Rock ร็อก ยอดนิยม"),
            YouTubeSubCategory("music_rnb", "R&B", query = "เพลง R&B Soul ยอดนิยม"),
            YouTubeSubCategory("music_jazz", "Jazz", query = "Jazz Music เพลงแจ๊ส"),
            YouTubeSubCategory("music_hiphop", "Hip-Hop", query = "เพลง Hip-Hop Rap แร็พ"),
            YouTubeSubCategory("music_edm", "EDM", query = "EDM Dance Remix"),
            YouTubeSubCategory("music_lukthung", "ลูกทุ่ง", query = "เพลงลูกทุ่ง ยอดนิยม")
        )
        YouTubeFeedTab.NEWS -> listOf(
            YouTubeSubCategory("news_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("news_thai", "ข่าวไทยวันนี้", query = "ข่าววันนี้ ล่าสุด ประเทศไทย"),
            YouTubeSubCategory("news_talk", "โหนกระแส / วิเคราะห์", query = "โหนกระแส วิเคราะห์ข่าว ล่าสุด"),
            YouTubeSubCategory("news_world", "ต่างประเทศ", query = "ข่าวต่างประเทศ โลก ล่าสุด"),
            YouTubeSubCategory("news_econ", "เศรษฐกิจ / การเงิน", query = "ข่าวเศรษฐกิจ การเงิน หุ้น"),
            YouTubeSubCategory("news_tech", "ไอที / รถยนต์", query = "ข่าวไอที เทคโนโลยี รถยนต์ EV"),
            YouTubeSubCategory("news_sport", "กีฬา", query = "ข่าวกีฬา ฟุตบอล ไฮไลท์")
        )
        YouTubeFeedTab.KIDS -> listOf(
            YouTubeSubCategory("kids_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("kids_cartoon", "การ์ตูนพากย์ไทย", query = "การ์ตูนเด็ก พากย์ไทย ตอนล่าสุด"),
            YouTubeSubCategory("kids_songs", "เพลงเด็ก", query = "เพลงเด็ก ก ไก่ ABC เพลงอนุบาล"),
            YouTubeSubCategory("kids_story", "นิทานก่อนนอน", query = "นิทานก่อนนอน เด็ก พากย์ไทย"),
            YouTubeSubCategory("kids_edu", "เสริมพัฒนาการ", query = "การ์ตูนความรู้ เสริมพัฒนาการเด็ก"),
            YouTubeSubCategory("kids_family", "แอนิเมชัน / ครอบครัว", query = "การ์ตูนแอนิเมชัน ครอบครัว พากย์ไทย")
        )
        YouTubeFeedTab.GAMING -> listOf(
            YouTubeSubCategory("gaming_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("gaming_moba", "RoV / MOBA", query = "RoV ไฮไลท์ แข่งขัน"),
            YouTubeSubCategory("gaming_sandbox", "Minecraft / Roblox", query = "Minecraft Roblox ภาษาไทย"),
            YouTubeSubCategory("gaming_gta", "GTA V / Roleplay", query = "GTA V Roleplay ไทย"),
            YouTubeSubCategory("gaming_fps", "FPS / Battle Royale", query = "Valorant Free Fire PUBG ไทย"),
            YouTubeSubCategory("gaming_cast", "แคสเกม / รีวิว", query = "แคสเกม รีวิวเกมใหม่ ภาษาไทย")
        )
        YouTubeFeedTab.LIVE -> listOf(
            YouTubeSubCategory("live_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("live_news", "ข่าวสด", query = "ข่าวสด ไลฟ์สด ไทยรัฐ ช่อง 3"),
            YouTubeSubCategory("live_music", "เพลงสด / 24 ชม.", query = "ฟังเพลงสด 24 ชั่วโมง ไลฟ์สด"),
            YouTubeSubCategory("live_game", "เกมสด", query = "สตรีมเกมสด RoV Valorant"),
            YouTubeSubCategory("live_sport", "กีฬาสด", query = "ถ่ายทอดสด กีฬา ฟุตบอล"),
            YouTubeSubCategory("live_chill", "Lofi / ธรรมชาติ", query = "Lofi Chill ธรรมชาติ ไลฟ์สด 24 ชม")
        )
        YouTubeFeedTab.SUBSCRIPTIONS -> listOf(
            YouTubeSubCategory("sub_all", "ทั่วไป", YouTubeSubFilterMode.DEFAULT_FEED),
            YouTubeSubCategory("sub_today", "วันนี้ / ล่าสุด", YouTubeSubFilterMode.SUB_TODAY),
            YouTubeSubCategory("sub_live", "ไลฟ์สด", YouTubeSubFilterMode.SUB_LIVE),
            YouTubeSubCategory("sub_long", "คลิปยาว 15น.+", YouTubeSubFilterMode.SUB_LONG),
            YouTubeSubCategory("sub_shorts", "คลิปสั้น / Shorts", YouTubeSubFilterMode.SUB_SHORTS)
        )
        else -> emptyList()
    }
}

data class YouTubePagedResult(
    val items: List<YouTubeVideoItem>,
    val continuationToken: String? = null,
    val continuationIsSearch: Boolean = false
)

data class YouTubeChannelItem(
    val channelId: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val subscriberText: String = ""
)

data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val category: String = "ทั่วไป",
    val tags: String = "",
    val state: String = "",
    val logoUrl: String? = null,
    val codec: String = "",
    val bitrate: Int = 0,
    val isFavorite: Boolean = false
)

data class YouTubeVideoItem(
    val url: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long = 0L,
    val viewCount: Long = 0L,
    val isLive: Boolean = false,
    val durationText: String = "",
    val subtitleMeta: String = "",
    val channelId: String = ""
)

data class YouTubeAudioTrack(
    val id: String,
    val label: String,
    val audioUrl: String,
    val languageCode: String = "",
    val isOriginal: Boolean = false,
    val container: String = "mp4"
)

data class YouTubeStreamOption(
    val label: String,
    val height: Int,
    val videoUrl: String,
    val audioUrl: String? = null,
    val isHls: Boolean = false,
    val container: String = "mp4"
)

data class WatchProgressEntry(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

data class OfflineVideoItem(
    val videoId: String,
    val url: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Long,
    val durationText: String,
    val qualityLabel: String,
    val filePath: String,
    val thumbnailPath: String?,
    val thumbnailUrl: String?,
    val fileSizeBytes: Long,
    val downloadedAt: Long
) {
    fun toYouTubeVideoItem(): YouTubeVideoItem = YouTubeVideoItem(
        url = url,
        title = title,
        channelName = channelName,
        thumbnailUrl = thumbnailPath?.let { "file://$it" } ?: thumbnailUrl,
        durationSeconds = durationSeconds,
        isLive = false,
        durationText = durationText
    )
}

data class OfflineDownloadProgress(
    val videoId: String,
    val url: String,
    val title: String,
    val progressPercent: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val stageLabel: String
)

data class StorageUsageInfo(
    val totalBytes: Long,
    val freeBytes: Long,
    val systemUsedBytes: Long,
    val offlineUsedBytes: Long,
    val offlineCount: Int
)

data class YouTubePlaybackTracking(
    val videoId: String,
    val playbackUrl: String,
    val watchtimeUrl: String,
    val cpn: String,
    val lengthSeconds: Long = 0L
)

data class YouTubeExtractedStreams(
    val video: YouTubeVideoItem,
    val options: List<YouTubeStreamOption>,
    val audioTracks: List<YouTubeAudioTrack> = emptyList(),
    val selectedAudioIndex: Int = 0,
    val relatedVideos: List<YouTubeVideoItem> = emptyList(),
    val tracking: YouTubePlaybackTracking? = null,
    val sourceClient: String = ""
)

data class GoogleAccountState(
    val isLoggedIn: Boolean = false,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val isStartingLogin: Boolean = false,
    val isPollingLogin: Boolean = false,
    val authError: String? = null
)

sealed interface ActiveMedia {
    val title: String
    val subtitle: String

    data class M3u(val channel: M3uChannel) : ActiveMedia {
        override val title: String get() = channel.name
        override val subtitle: String get() = "TV / M3U • ${channel.group}"
    }

    data class Radio(val station: RadioStation) : ActiveMedia {
        override val title: String get() = station.name
        override val subtitle: String get() = buildString {
            append("Radio")
            if (station.category.isNotBlank()) append(" • ${station.category}")
            if (station.bitrate > 0) append(" • ${station.bitrate} kbps")
        }
    }

    data class YouTube(
        val video: YouTubeVideoItem,
        val options: List<YouTubeStreamOption>,
        val selectedIndex: Int,
        val audioTracks: List<YouTubeAudioTrack> = emptyList(),
        val selectedAudioIndex: Int = 0,
        val relatedVideos: List<YouTubeVideoItem> = emptyList(),
        val isOffline: Boolean = false
    ) : ActiveMedia {
        override val title: String get() = video.title
        override val subtitle: String get() = video.channelName
    }
}
