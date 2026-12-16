package com.jaecoo.gmaps.music

data class GoogleAccountState(
    val isLoggedIn: Boolean = false,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val isStartingLogin: Boolean = false,
    val isPollingLogin: Boolean = false,
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val authError: String? = null
)

enum class MusicFeedTab(
    val label: String,
    val requiresAuth: Boolean = false
) {
    HOME("แนะนำ & ฮิต"),
    PLAYLISTS("เพลย์ลิสต์"),
    LIBRARY("ประวัติ & ที่ติดตาม"),
    SEARCH("ค้นหาเพลง"),
    QUEUE("คิวเล่น")
}

data class MusicTrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long = 0L,
    val durationText: String = "",
    val subtitleMeta: String = "",
    val isLive: Boolean = false
)

data class MusicPlaylistItem(
    val playlistId: String,
    val url: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val trackCountText: String = ""
)

data class MusicStreamOption(
    val label: String,
    val height: Int,
    val streamUrl: String,
    val audioOnlyUrl: String? = null,
    val isHls: Boolean = false,
    val userAgent: String = ""
)

data class ExtractedMusicStream(
    val track: MusicTrackItem,
    val options: List<MusicStreamOption>,
    val relatedTracks: List<MusicTrackItem> = emptyList(),
    val sourceClient: String = ""
)

data class MusicPlayerState(
    val currentTrack: MusicTrackItem? = null,
    val queue: List<MusicTrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolvingStream: Boolean = false,
    val isPopupActive: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null
)
