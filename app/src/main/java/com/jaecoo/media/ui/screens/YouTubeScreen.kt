package com.jaecoo.media.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jaecoo.media.data.GoogleAccountState
import com.jaecoo.media.data.OfflineDownloadProgress
import com.jaecoo.media.data.OfflineVideoItem
import com.jaecoo.media.data.StorageUsageInfo
import com.jaecoo.media.data.WatchProgressEntry
import com.jaecoo.media.data.YouTubeChannelItem
import com.jaecoo.media.data.YouTubeFeedTab
import com.jaecoo.media.data.YouTubeSubCategory
import com.jaecoo.media.data.YouTubeVideoItem
import com.jaecoo.media.data.youTubeSubCategoriesForTab
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.player.YouTubeRepeatMode
import com.jaecoo.media.remote.QrCodeHelper
import com.jaecoo.media.ui.YouTubeUiState
import com.jaecoo.media.ui.theme.AccentBlue
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary
import com.jaecoo.media.ui.theme.YouTubeRed

@Composable
fun YouTubeScreen(
    uiState: YouTubeUiState,
    accountState: GoogleAccountState,
    playingVideoUrl: String?,
    playingChannelName: String?,
    onQueryChange: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    onSelectFeedTab: (YouTubeFeedTab) -> Unit,
    onSelectSubCategory: (YouTubeFeedTab, YouTubeSubCategory) -> Unit,
    onSelectPage: (Int) -> Unit,
    onNextPage: () -> Unit,
    onDeleteSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onOpenChannel: (YouTubeChannelItem) -> Unit,
    onBackToChannels: () -> Unit,
    onPlayVideo: (YouTubeVideoItem) -> Unit,
    onStartGoogleLogin: () -> Unit,
    onCancelGoogleLogin: () -> Unit,
    onSignOutGoogle: () -> Unit,
    offlineVideos: List<OfflineVideoItem> = emptyList(),
    offlineDownloads: Map<String, OfflineDownloadProgress> = emptyMap(),
    storageInfo: StorageUsageInfo = StorageUsageInfo(0L, 0L, 0L, 0L, 0),
    watchProgressMap: Map<String, WatchProgressEntry> = emptyMap(),
    onDownloadOffline: (YouTubeVideoItem) -> Unit = {},
    onCancelOfflineDownload: (String) -> Unit = {},
    onPlayOfflineVideo: (OfflineVideoItem) -> Unit = {},
    onDeleteOfflineVideo: (String) -> Unit = {},
    onDeleteAllOfflineVideos: () -> Unit = {},
    onAddToPlayNext: (YouTubeVideoItem) -> Unit = {},
    onMovePlayNext: (Int, Int) -> Unit = { _, _ -> },
    onMovePlayNextToFirst: (Int) -> Unit = {},
    onRemovePlayNext: (Int, String) -> Unit = { _, _ -> },
    onClearPlayNext: () -> Unit = {},
    repeatMode: YouTubeRepeatMode = YouTubeRepeatMode.OFF,
    onCycleRepeatMode: () -> Unit = {},
    onDismissStatusMessage: () -> Unit = {}
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var showAccountDialog by remember { mutableStateOf(false) }
    var showClearOfflineDialog by remember { mutableStateOf(false) }
    val searchInteractionSource = remember { MutableInteractionSource() }

    LaunchedEffect(searchInteractionSource) {
        searchInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                onSearchFocusChanged(true)
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage != null) {
            kotlinx.coroutines.delay(2_800L)
            onDismissStatusMessage()
        }
    }

    if (showAccountDialog || accountState.isStartingLogin || accountState.isPollingLogin || accountState.authError != null) {
        GoogleAccountDialog(
            accountState = accountState,
            onStartLogin = onStartGoogleLogin,
            onCancelLogin = {
                onCancelGoogleLogin()
                showAccountDialog = false
            },
            onSignOut = {
                onSignOutGoogle()
                showAccountDialog = false
            },
            onDismiss = {
                if (accountState.isPollingLogin || accountState.isStartingLogin || accountState.authError != null) {
                    onCancelGoogleLogin()
                }
                showAccountDialog = false
            }
        )
    }

    if (showClearOfflineDialog) {
        AlertDialog(
            onDismissRequest = { showClearOfflineDialog = false },
            containerColor = SurfaceDark,
            title = {
                Text(
                    tr("ลบวิดีโอ Offline ทั้งหมด?", "Delete All Offline Videos?"),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    tr(
                        "ต้องการลบวิดีโอ Offline ทั้งหมด ${offlineVideos.size} คลิป (${formatSizeBytes(storageInfo.offlineUsedBytes)}) ออกจากเครื่องใช่ไหมครับ?",
                        "Delete all ${offlineVideos.size} offline videos (${formatSizeBytes(storageInfo.offlineUsedBytes)}) from device storage?"
                    ),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearOfflineDialog = false
                        onDeleteAllOfflineVideos()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed)
                ) {
                    Text(tr("ลบทั้งหมด", "Delete All"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearOfflineDialog = false }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextPrimary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Search + Google Account Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        tr("ค้นหา YouTube / วางลิงก์...", "Search YouTube / Paste URL..."),
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "ล้างคำค้นหา",
                                tint = TextSecondary
                            )
                        }
                    }
                },
                singleLine = true,
                interactionSource = searchInteractionSource,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        onSearch(null)
                    }
                ),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YouTubeRed,
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 0.dp)
                    .onFocusChanged {
                        if (it.isFocused) {
                            onSearchFocusChanged(true)
                        }
                    }
            )

            Button(
                onClick = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    onSearch(null)
                },
                modifier = Modifier.height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
                contentPadding = PaddingValues(horizontal = 14.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(tr("ค้นหา", "Search"), color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            }

            // Google Account Button (SmartTube Style)
            Surface(
                modifier = Modifier
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = 1.dp,
                        color = if (accountState.isLoggedIn) Color(0xFF22C55E) else BorderSubtle,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { showAccountDialog = true },
                color = SurfaceElevated
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "บัญชี Google",
                        tint = if (accountState.isLoggedIn) Color(0xFF22C55E) else AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    if (accountState.isLoggedIn && !accountState.accountName.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = accountState.accountName.take(10),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // SmartTube Category Rail
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(YouTubeFeedTab.entries) { tab ->
                val selected = !uiState.isSearchMode && uiState.selectedFeedTab == tab
                val isOfflineTabBtn = tab == YouTubeFeedTab.OFFLINE
                val borderColor = when {
                    isOfflineTabBtn && selected -> Color(0xFF67E8F9)
                    isOfflineTabBtn -> AccentCyan
                    selected -> YouTubeRed
                    else -> BorderSubtle
                }
                val bgColor = when {
                    isOfflineTabBtn && selected -> Color(0xFF0891B2)
                    isOfflineTabBtn -> Color(0xFF0D2D3E)
                    selected -> Color(0xFF2E1216)
                    else -> SurfaceElevated
                }
                val iconTint = when {
                    isOfflineTabBtn && selected -> Color.White
                    isOfflineTabBtn -> AccentCyan
                    selected -> YouTubeRed
                    else -> TextSecondary
                }
                val textTint = when {
                    selected -> Color.White
                    isOfflineTabBtn -> AccentCyan
                    else -> TextSecondary
                }
                Surface(
                    modifier = Modifier
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = if (selected || isOfflineTabBtn) 2.dp else 1.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            keyboard?.hide()
                            onSelectFeedTab(tab)
                        },
                    color = bgColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = feedTabIcon(tab),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val tabLabel = when (tab) {
                            YouTubeFeedTab.HOME -> tr("หน้าแรก", "Home")
                            YouTubeFeedTab.HISTORY -> tr("ประวัติ", "History")
                            YouTubeFeedTab.OFFLINE -> if (offlineVideos.isNotEmpty()) "Offline VDO (${offlineVideos.size})" else "Offline VDO"
                            YouTubeFeedTab.PLAY_NEXT -> tr("เล่นต่อ", "Play Next")
                            YouTubeFeedTab.MUSIC -> tr("เพลง", "Music")
                            YouTubeFeedTab.NEWS -> tr("ข่าว", "News")
                            YouTubeFeedTab.KIDS -> tr("เด็ก", "Kids")
                            YouTubeFeedTab.GAMING -> tr("เกม", "Gaming")
                            YouTubeFeedTab.LIVE -> tr("ไลฟ์", "Live")
                            YouTubeFeedTab.SUBSCRIPTIONS -> tr("ติดตาม", "Subscriptions")
                            YouTubeFeedTab.THIS_CHANNEL -> tr("ช่องนี้", "This Channel")
                            YouTubeFeedTab.SEARCH_HISTORY -> tr("ประวัติค้นหา", "Search History")
                            YouTubeFeedTab.CHANNELS -> tr("ช่อง", "Channels")
                        }
                        Text(
                            text = tabLabel,
                            color = textTint,
                            fontWeight = if (selected || isOfflineTabBtn) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Sub-Category Rail for Home, Music, News, Kids, Gaming, Live, and Subscriptions
        val subCategories = remember(uiState.selectedFeedTab) {
            youTubeSubCategoriesForTab(uiState.selectedFeedTab)
        }
        if (!uiState.isSearchMode && subCategories.isNotEmpty()) {
            val activeSubId = uiState.selectedSubCategoryIds[uiState.selectedFeedTab]
                ?: subCategories.first().id
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(subCategories, key = { it.id }) { sub ->
                    val selected = sub.id == activeSubId
                    Surface(
                        modifier = Modifier
                            .height(46.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) AccentCyan else BorderSubtle,
                                shape = RoundedCornerShape(22.dp)
                            )
                            .clickable {
                                keyboard?.hide()
                                onSelectSubCategory(uiState.selectedFeedTab, sub)
                            },
                        color = if (selected) Color(0xFF0E2B3D) else SurfaceDark
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sub.label,
                                color = if (selected) AccentCyan else TextSecondary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 15.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isExtractingStream) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF102A3D)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCyan)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(tr("กำลังโหลดสตรีม JaecooMedia (ไม่มีโฆษณา)...", "Loading ad-free JaecooMedia stream..."), color = AccentCyan, fontSize = 13.sp)
                }
            }
        }

        uiState.statusMessage?.let { statusMsg ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0E2A3A)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = statusMsg,
                        color = AccentCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissStatusMessage, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        uiState.errorMessage?.let { err ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF7F1D1D)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = err,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    if (!uiState.isSearchMode && uiState.selectedFeedTab.requiresAuth && !accountState.isLoggedIn) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                showAccountDialog = true
                                onStartGoogleLogin()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                        ) {
                            Text(tr("เข้าสู่ระบบบัญชี Google (TV)", "Sign in with Google (TV)"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        val pageSize = YouTubeUiState.PAGE_SIZE
        val isChannelsGrid = !uiState.isSearchMode &&
            uiState.selectedFeedTab == YouTubeFeedTab.CHANNELS &&
            uiState.openedChannel == null
        val isSearchHistoryTab = !uiState.isSearchMode &&
            uiState.selectedFeedTab == YouTubeFeedTab.SEARCH_HISTORY
        val isOfflineTab = !uiState.isSearchMode &&
            uiState.selectedFeedTab == YouTubeFeedTab.OFFLINE
        val offlineByVideoId = remember(offlineVideos) {
            offlineVideos.associateBy { it.videoId }
        }

        val gridState = rememberLazyGridState()
        LaunchedEffect(uiState.currentPage, uiState.selectedFeedTab, uiState.selectedSubCategoryIds, uiState.isSearchMode, uiState.openedChannel) {
            gridState.scrollToItem(0)
        }

        if (uiState.isLoadingList) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = YouTubeRed)
            }
        } else if (isSearchHistoryTab) {
            val totalHistory = uiState.searchHistory.size
            val totalPages = ((totalHistory + pageSize - 1) / pageSize).coerceAtLeast(1)
            val safePage = uiState.currentPage.coerceIn(1, totalPages)
            val pagedHistory = uiState.searchHistory.drop((safePage - 1) * pageSize).take(pageSize)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ประวัติการค้นหา ($totalHistory รายการ)",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                if (totalHistory > 0) {
                    OutlinedButton(
                        onClick = onClearSearchHistory,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = YouTubeRed)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "ล้างทั้งหมด",
                            tint = YouTubeRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ล้างทั้งหมด", color = YouTubeRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (uiState.searchHistory.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "ยังไม่มีประวัติการค้นหา — พิมพ์คำค้นหาด้านบนแล้วกด ค้นหา",
                        color = TextSecondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 260.dp),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(
                        items = pagedHistory,
                        key = { it }
                    ) { q ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    keyboard?.hide()
                                    onSearch(q)
                                },
                            color = SurfaceDark
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = AccentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = q,
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteSearchHistory(q) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "ลบคำค้นหา",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        YouTubePaginationFooter(
                            currentPage = safePage,
                            totalLoadedPages = totalPages,
                            hasMoreRemote = false,
                            isLoadingMore = false,
                            onSelectPage = onSelectPage,
                            onNextPage = onNextPage
                        )
                    }
                }
            }
        } else if (isOfflineTab) {
            Column(modifier = Modifier.fillMaxSize()) {
                OfflineStorageCard(
                    storageInfo = storageInfo,
                    hasVideos = offlineVideos.isNotEmpty(),
                    onDeleteAll = { showClearOfflineDialog = true }
                )

                if (offlineDownloads.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        offlineDownloads.values.forEach { dl ->
                            OfflineActiveDownloadRow(
                                progress = dl,
                                onCancel = { onCancelOfflineDownload(dl.videoId) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (offlineVideos.isEmpty() && offlineDownloads.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = tr(
                                "ยังไม่มีวิดีโอ Offline — กดปุ่ม \"โหลด Offline\" บนการ์ดคลิป หรือระหว่างเล่นวิดีโอเพื่อบันทึกไว้ดูตอนไม่มีเน็ต",
                                "No Offline videos yet — tap the download icon on any video card or player to save videos for offline playback."
                            ),
                            color = TextSecondary,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 120.dp)
                    ) {
                        items(offlineVideos, key = { it.videoId }) { entry ->
                            val video = entry.toYouTubeVideoItem()
                            val prog = watchProgressMap[entry.videoId]
                            SmartTubeVideoCard(
                                video = video,
                                isPlaying = video.url == playingVideoUrl,
                                watchProgress = prog,
                                offlineEntry = entry,
                                activeDownload = null,
                                showDeleteAction = true,
                                showAddToQueueAction = video.url != playingVideoUrl,
                                onAddToQueueClick = { onAddToPlayNext(video) },
                                onDownloadClick = {},
                                onCancelDownloadClick = {},
                                onDeleteOfflineClick = { onDeleteOfflineVideo(entry.videoId) },
                                onClick = { onPlayOfflineVideo(entry) }
                            )
                        }
                    }
                }
            }
        } else if (isChannelsGrid) {
            if (uiState.channels.isEmpty() && uiState.errorMessage == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (accountState.isLoggedIn) "ไม่พบช่องที่ติดตามอยู่" else "กรุณาเข้าสู่ระบบบัญชี Google เพื่อดูช่องที่ติดตาม",
                        color = TextSecondary,
                        fontSize = 15.sp
                    )
                }
            } else {
                val totalChannels = uiState.channels.size
                val totalPages = ((totalChannels + pageSize - 1) / pageSize).coerceAtLeast(1)
                val safePage = uiState.currentPage.coerceIn(1, totalPages)
                val pagedChannels = uiState.channels.drop((safePage - 1) * pageSize).take(pageSize)

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(
                        items = pagedChannels,
                        key = { it.channelId },
                        contentType = { "yt_channel" }
                    ) { ch ->
                        SmartTubeChannelCard(
                            channel = ch,
                            onClick = { onOpenChannel(ch) }
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        YouTubePaginationFooter(
                            currentPage = safePage,
                            totalLoadedPages = totalPages,
                            hasMoreRemote = false,
                            isLoadingMore = false,
                            onSelectPage = onSelectPage,
                            onNextPage = onNextPage
                        )
                    }
                }
            }
        } else {
            if (!uiState.isSearchMode &&
                uiState.selectedFeedTab == YouTubeFeedTab.CHANNELS &&
                uiState.openedChannel != null
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onBackToChannels) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "กลับ",
                            tint = AccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("รายชื่อช่องทั้งหมด", color = AccentCyan, fontSize = 13.sp)
                    }
                    Text(
                        text = uiState.openedChannel.title,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (!uiState.isSearchMode &&
                uiState.selectedFeedTab == YouTubeFeedTab.THIS_CHANNEL &&
                !playingChannelName.isNullOrBlank()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountBox,
                        contentDescription = null,
                        tint = YouTubeRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "วิดีโออื่นๆ ของช่อง: $playingChannelName",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (!uiState.isSearchMode && uiState.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlaylistPlay,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = tr(
                                "คิวเล่นถัดไปตามลำดับ (${uiState.videos.size} คลิป) — เล่นจาก #1",
                                "Play Next Queue (${uiState.videos.size}) — Plays #1 first"
                            ),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val repeatActive = repeatMode != YouTubeRepeatMode.OFF
                        val repeatTint = when (repeatMode) {
                            YouTubeRepeatMode.REPEAT_ALL -> AccentCyan
                            YouTubeRepeatMode.REPEAT_ONE -> FavoriteGold
                            YouTubeRepeatMode.OFF -> TextSecondary
                        }
                        OutlinedButton(
                            onClick = onCycleRepeatMode,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (repeatMode == YouTubeRepeatMode.REPEAT_ONE) {
                                    Icons.Default.RepeatOne
                                } else {
                                    Icons.Default.Repeat
                                },
                                contentDescription = null,
                                tint = repeatTint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when (repeatMode) {
                                    YouTubeRepeatMode.OFF -> tr("วนซ้ำ: ปิด", "Repeat: Off")
                                    YouTubeRepeatMode.REPEAT_ALL -> tr("วนซ้ำรายการ", "Repeat All")
                                    YouTubeRepeatMode.REPEAT_ONE -> tr("วนซ้ำคลิปนี้", "Repeat One")
                                },
                                color = if (repeatActive) repeatTint else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (uiState.videos.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onClearPlayNext,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = YouTubeRed, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("ล้างคิว", "Clear"), color = YouTubeRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            if (uiState.videos.isEmpty() && uiState.errorMessage == null) {
                val emptyText = when {
                    !uiState.isSearchMode && uiState.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT ->
                        "ยังไม่มีรายการ Play Next — กดเลือกวิดีโอเพื่อเล่นและสร้างรายการถัดไปอัตโนมัติ"
                    !uiState.isSearchMode && uiState.selectedFeedTab == YouTubeFeedTab.THIS_CHANNEL ->
                        if (playingChannelName.isNullOrBlank()) {
                            "ยังไม่ได้เปิดเล่นวิดีโอ — กดเล่นคลิป YouTube ก่อนเพื่อดูรายการอื่นของช่องนี้"
                        } else {
                            "ไม่พบวิดีโอเพิ่มเติมของช่อง $playingChannelName"
                        }
                    !uiState.isSearchMode && uiState.selectedFeedTab == YouTubeFeedTab.HISTORY ->
                        "ยังไม่มีประวัติการรับชม — เล่นคลิปเพื่อบันทึกอัตโนมัติ (หรือเข้าสู่ระบบบัญชี Google เพื่อซิงก์ประวัติ YouTube)"
                    else -> "ไม่พบวิดีโอในหมวดนี้"
                }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = emptyText,
                        color = TextSecondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            } else {
                val totalVideos = uiState.videos.size
                val totalPages = ((totalVideos + pageSize - 1) / pageSize).coerceAtLeast(1)
                val safePage = uiState.currentPage.coerceIn(1, totalPages)
                val pageOffset = (safePage - 1) * pageSize
                val pagedVideos = uiState.videos.drop(pageOffset).take(pageSize)
                val isPlayNextTab = !uiState.isSearchMode && uiState.selectedFeedTab == YouTubeFeedTab.PLAY_NEXT

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    itemsIndexed(pagedVideos, key = { _, v -> v.url }) { localIdx, video ->
                        val globalIdx = pageOffset + localIdx
                        val vidKey = extractYouTubeVideoKey(video.url)
                        SmartTubeVideoCard(
                            video = video,
                            isPlaying = video.url == playingVideoUrl,
                            watchProgress = watchProgressMap[vidKey],
                            offlineEntry = offlineByVideoId[vidKey],
                            activeDownload = offlineDownloads[vidKey],
                            showDeleteAction = false,
                            queuePosition = if (isPlayNextTab) globalIdx + 1 else null,
                            showQueueControls = isPlayNextTab,
                            canMoveUp = globalIdx > 0,
                            canMoveDown = globalIdx < totalVideos - 1,
                            showAddToQueueAction = !isPlayNextTab && video.url != playingVideoUrl,
                            onMoveToFirstClick = { onMovePlayNextToFirst(globalIdx) },
                            onMoveUpClick = { onMovePlayNext(globalIdx, -1) },
                            onMoveDownClick = { onMovePlayNext(globalIdx, 1) },
                            onRemoveFromQueueClick = { onRemovePlayNext(globalIdx, video.url) },
                            onAddToQueueClick = { onAddToPlayNext(video) },
                            onDownloadClick = { onDownloadOffline(video) },
                            onCancelDownloadClick = { offlineDownloads[vidKey]?.let { onCancelOfflineDownload(it.videoId) } },
                            onDeleteOfflineClick = {},
                            onClick = { onPlayVideo(video) }
                        )
                    }

                    if (totalVideos > 0) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            YouTubePaginationFooter(
                                currentPage = safePage,
                                totalLoadedPages = totalPages,
                                hasMoreRemote = !uiState.continuationToken.isNullOrBlank(),
                                isLoadingMore = uiState.isLoadingMore,
                                onSelectPage = onSelectPage,
                                onNextPage = onNextPage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartTubeChannelCard(
    channel: YouTubeChannelItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val avatarReq = remember(channel.thumbnailUrl) {
        channel.thumbnailUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(160)
                .allowRgb565(true)
                .crossfade(false)
                .build()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = SurfaceDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Subscriptions,
                    contentDescription = null,
                    tint = YouTubeRed,
                    modifier = Modifier.size(30.dp)
                )
                if (avatarReq != null) {
                    AsyncImage(
                        model = avatarReq,
                        contentDescription = channel.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = channel.title,
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(42.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            val sub = channel.subscriberText.ifBlank { "แตะดูคลิปในช่อง" }
            Text(
                text = sub,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OfflineStorageCard(
    storageInfo: StorageUsageInfo,
    hasVideos: Boolean,
    onDeleteAll: () -> Unit
) {
    val total = storageInfo.totalBytes.coerceAtLeast(1L)
    val usedFraction = (storageInfo.systemUsedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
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
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = tr(
                                "พื้นที่เก็บข้อมูล Offline VDO (${storageInfo.offlineCount} คลิป • ใช้ไป ${formatSizeBytes(storageInfo.offlineUsedBytes)})",
                                "Offline VDO Storage (${storageInfo.offlineCount} videos • ${formatSizeBytes(storageInfo.offlineUsedBytes)} used)"
                            ),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "พื้นที่เครื่องทั้งหมด ${formatSizeBytes(storageInfo.totalBytes)} • ใช้ไปแล้ว ${formatSizeBytes(storageInfo.systemUsedBytes)} • เหลือว่าง ${formatSizeBytes(storageInfo.freeBytes)}",
                                "Total ${formatSizeBytes(storageInfo.totalBytes)} • Used ${formatSizeBytes(storageInfo.systemUsedBytes)} • Free ${formatSizeBytes(storageInfo.freeBytes)}"
                            ),
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                if (hasVideos) {
                    OutlinedButton(
                        onClick = onDeleteAll,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = YouTubeRed),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = YouTubeRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("ลบทั้งหมด", "Delete All"), color = YouTubeRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            LinearProgressIndicator(
                progress = { usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = AccentCyan,
                trackColor = SurfaceElevated
            )
        }
    }
}

@Composable
private fun OfflineActiveDownloadRow(
    progress: OfflineDownloadProgress,
    onCancel: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, AccentCyan.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0E2A3A)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${progress.stageLabel} ${progress.progressPercent}%",
                        color = AccentCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, contentDescription = tr("ยกเลิก", "Cancel"), tint = YouTubeRed)
                }
            }
            LinearProgressIndicator(
                progress = { (progress.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = AccentCyan,
                trackColor = SurfaceElevated
            )
        }
    }
}

@Composable
private fun SmartTubeVideoCard(
    video: YouTubeVideoItem,
    isPlaying: Boolean,
    watchProgress: WatchProgressEntry? = null,
    offlineEntry: OfflineVideoItem? = null,
    activeDownload: OfflineDownloadProgress? = null,
    showDeleteAction: Boolean = false,
    queuePosition: Int? = null,
    showQueueControls: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    showAddToQueueAction: Boolean = false,
    onMoveToFirstClick: () -> Unit = {},
    onMoveUpClick: () -> Unit = {},
    onMoveDownClick: () -> Unit = {},
    onRemoveFromQueueClick: () -> Unit = {},
    onAddToQueueClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onCancelDownloadClick: () -> Unit = {},
    onDeleteOfflineClick: () -> Unit = {},
    onClick: () -> Unit
) {
    val resumePosMs = watchProgress?.positionMs ?: 0L
    val totalDurMs = (watchProgress?.durationMs ?: 0L).takeIf { it > 0L } ?: (video.durationSeconds * 1000L)
    val hasResume = !video.isLive && resumePosMs >= 4_000L
    val progressRatio = if (hasResume && totalDurMs > 0L) {
        (resumePosMs.toFloat() / totalDurMs.toFloat()).coerceIn(0.03f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isPlaying) 2.dp else 1.dp,
                color = if (isPlaying) YouTubeRed else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (isPlaying) Color(0xFF231419) else SurfaceDark
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                val badge = when {
                    video.isLive -> "LIVE"
                    video.durationText.isNotBlank() -> video.durationText
                    else -> formatDuration(video.durationSeconds)
                }
                if (badge.isNotEmpty()) {
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(
                                if (video.isLive) YouTubeRed else Color(0xCC000000),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                if (hasResume) {
                    Text(
                        text = tr(
                            "▶ ต่อที่ ${formatDuration(resumePosMs / 1000L)}",
                            "▶ Resume ${formatDuration(resumePosMs / 1000L)}"
                        ),
                        color = Color(0xFF031525),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .background(AccentCyan, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                if (queuePosition != null) {
                    val isFirst = queuePosition == 1
                    Text(
                        text = if (isFirst) tr("#1 ถัดไป", "#1 Up Next") else "#$queuePosition",
                        color = if (isFirst) Color(0xFF031525) else Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .background(
                                if (isFirst) AccentCyan else Color(0xCC0F172A),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                if (offlineEntry != null) {
                    Text(
                        text = if (showDeleteAction) {
                            "Offline • ${offlineEntry.qualityLabel} • ${formatSizeBytes(offlineEntry.fileSizeBytes)}"
                        } else {
                            "Offline"
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(if (queuePosition != null) Alignment.TopEnd else Alignment.TopStart)
                            .padding(8.dp)
                            .background(Color(0xCC0E7490), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0xBB000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = YouTubeRed, modifier = Modifier.size(32.dp))
                    }
                }

                if (progressRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color(0x88000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressRatio)
                                .height(4.dp)
                                .background(AccentCyan)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    val metaText = listOf(
                        video.channelName,
                        video.subtitleMeta.ifBlank {
                            if (video.viewCount > 0) formatViews(video.viewCount) else ""
                        }
                    ).filter { it.isNotBlank() }.joinToString(" • ")

                    Text(
                        text = metaText,
                        color = if (isPlaying) YouTubeRed else TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showAddToQueueAction) {
                    IconButton(
                        onClick = onAddToQueueClick,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0E2A3A))
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = tr("เพิ่มเข้าคิวเล่นต่อ", "Add to Play Next"),
                            tint = AccentCyan,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                if (showDeleteAction) {
                    IconButton(
                        onClick = onDeleteOfflineClick,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF3B1518))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = tr("ลบวิดีโอ", "Delete"),
                            tint = YouTubeRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (!video.isLive) {
                    when {
                        activeDownload != null -> {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onCancelDownloadClick),
                                color = Color(0xFF102A3D)
                            ) {
                                Text(
                                    text = "${activeDownload.progressPercent}%",
                                    color = AccentCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                        offlineEntry != null -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0E2A1B)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = "Offline Ready",
                                    tint = Color(0xFF22C55E),
                                    modifier = Modifier.padding(8.dp).size(20.dp)
                                )
                            }
                        }
                        else -> {
                            IconButton(
                                onClick = onDownloadClick,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceElevated)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = tr("โหลดดู Offline", "Save Offline"),
                                    tint = AccentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (showQueueControls) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0B1324))
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    OutlinedButton(
                        onClick = onMoveToFirstClick,
                        enabled = canMoveUp,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (canMoveUp) Color(0xFF102A3D) else Color.Transparent
                        ),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerticalAlignTop,
                            contentDescription = tr("ขึ้น #1", "Top #1"),
                            tint = if (canMoveUp) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "#1",
                            color = if (canMoveUp) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    OutlinedButton(
                        onClick = onMoveUpClick,
                        enabled = canMoveUp,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = tr("เลื่อนขึ้น", "Move Up"),
                            tint = if (canMoveUp) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = tr("ขึ้น", "Up"),
                            color = if (canMoveUp) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    OutlinedButton(
                        onClick = onMoveDownClick,
                        enabled = canMoveDown,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = tr("เลื่อนลง", "Move Down"),
                            tint = if (canMoveDown) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = tr("ลง", "Dn"),
                            color = if (canMoveDown) AccentCyan else TextSecondary.copy(alpha = 0.4f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    IconButton(
                        onClick = onRemoveFromQueueClick,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF3B1518))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = tr("นำออกจากคิว", "Remove"),
                            tint = YouTubeRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun extractYouTubeVideoKey(url: String): String {
    Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
    Regex("""(?:youtu\.be|shorts|live|embed)/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)?.let { return it }
    return url.hashCode().toUInt().toString(16)
}

private fun formatSizeBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(java.util.Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}

@Composable
private fun GoogleAccountDialog(
    accountState: GoogleAccountState,
    onStartLogin: () -> Unit,
    onCancelLogin: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Text(
                text = tr("บัญชี Google (JaecooMedia TV)", "Google Account (JaecooMedia TV)"),
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    accountState.isStartingLogin -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AccentCyan)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("กำลังขอรหัสเชื่อมบัญชีจาก Google...", color = TextSecondary)
                        }
                    }
                    accountState.isPollingLogin && !accountState.userCode.isNullOrBlank() -> {
                        val qrUrl = accountState.verificationUrl
                            ?.takeIf { it.isNotBlank() }
                            ?: "https://www.google.com/device?user_code=${accountState.userCode}"
                        val qrBitmap = remember(qrUrl) {
                            QrCodeHelper.generateQrBitmap(qrUrl, 480)?.asImageBitmap()
                        }

                        Text(
                            text = "สแกน QR Code ด้วยกล้องมือถือได้เลย (ไม่ต้องพิมพ์เว็บเอง)",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (qrBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White
                                ) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = "QR Code ล็อกอินบัญชี Google",
                                        modifier = Modifier
                                            .size(210.dp)
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = "หรือเปิดเว็บ: ${qrUrl.substringBefore('?')}",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, AccentCyan, RoundedCornerShape(12.dp)),
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = accountState.userCode,
                                    color = AccentCyan,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(accountState.userCode)) }
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "คัดลอก", tint = AccentCyan, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("คัดลอก", color = AccentCyan, fontSize = 12.sp)
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("กำลังรอการยืนยันจากมือถือของคุณ...", color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    accountState.isLoggedIn -> {
                        Text(
                            text = "เข้าสู่ระบบแล้ว: ${accountState.accountName ?: "บัญชี Google"}",
                            color = Color(0xFF22C55E),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!accountState.accountEmail.isNullOrBlank()) {
                            Text(text = accountState.accountEmail, color = TextSecondary, fontSize = 13.sp)
                        }
                        Text(
                            text = "สามารถดูหน้าแรกส่วนตัว, ช่องที่ติดตาม และประวัติการรับชมได้แล้ว",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    else -> {
                        Text(
                            text = "ล็อกอินด้วยรหัส TV Device Code (ปลอดภัย ไม่ต้องพิมพ์รหัสผ่านบนจอรถ) เพื่อดูช่องที่ติดตามและประวัติรับชมของคุณ",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }

                accountState.authError?.let { err ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF7F1D1D)
                    ) {
                        Text(text = err, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        },
        confirmButton = {
            when {
                accountState.isStartingLogin || accountState.isPollingLogin -> {
                    TextButton(onClick = onCancelLogin) {
                        Text("ยกเลิก", color = YouTubeRed)
                    }
                }
                accountState.isLoggedIn -> {
                    Button(
                        onClick = onSignOut,
                        colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed)
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ออกจากระบบ", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    Button(
                        onClick = onStartLogin,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                    ) {
                        Text("ขอรหัสเข้าสู่ระบบ", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = {
            if (!accountState.isStartingLogin && !accountState.isPollingLogin) {
                OutlinedButton(onClick = onDismiss) {
                    Text("ปิด", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    )
}

private fun feedTabIcon(tab: YouTubeFeedTab): ImageVector {
    return when (tab) {
        YouTubeFeedTab.HOME -> Icons.Default.Home
        YouTubeFeedTab.MUSIC -> Icons.Default.MusicNote
        YouTubeFeedTab.NEWS -> Icons.Default.Newspaper
        YouTubeFeedTab.KIDS -> Icons.Default.ChildCare
        YouTubeFeedTab.GAMING -> Icons.Default.SportsEsports
        YouTubeFeedTab.LIVE -> Icons.Default.LiveTv
        YouTubeFeedTab.SUBSCRIPTIONS -> Icons.Default.Subscriptions
        YouTubeFeedTab.CHANNELS -> Icons.Default.VideoLibrary
        YouTubeFeedTab.HISTORY -> Icons.Default.History
        YouTubeFeedTab.OFFLINE -> Icons.Default.DownloadForOffline
        YouTubeFeedTab.PLAY_NEXT -> Icons.Default.PlaylistPlay
        YouTubeFeedTab.THIS_CHANNEL -> Icons.Default.AccountBox
        YouTubeFeedTab.SEARCH_HISTORY -> Icons.Default.Search
    }
}

@Composable
private fun YouTubePaginationFooter(
    currentPage: Int,
    totalLoadedPages: Int,
    hasMoreRemote: Boolean,
    isLoadingMore: Boolean,
    onSelectPage: (Int) -> Unit,
    onNextPage: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceDark
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Text(
                    text = tr("หน้า:", "Page:"),
                    color = TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 4.dp)
                )
            }

            if (currentPage > 1) {
                item {
                    OutlinedButton(
                        onClick = { onSelectPage(currentPage - 1) },
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text(tr("◀ ก่อนหน้า", "◀ Prev"), color = AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            items((1..totalLoadedPages).toList()) { page ->
                val isSelected = page == currentPage
                Surface(
                    modifier = Modifier
                        .height(40.dp)
                        .widthIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) YouTubeRed else BorderSubtle,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectPage(page) },
                    color = if (isSelected) YouTubeRed else SurfaceElevated
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = page.toString(),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (currentPage < totalLoadedPages || hasMoreRemote) {
                item {
                    Button(
                        onClick = onNextPage,
                        enabled = !isLoadingMore,
                        modifier = Modifier.height(40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentBlue,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        if (isLoadingMore) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("กำลังโหลด...", "Loading..."), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            val label = if (currentPage < totalLoadedPages) tr("ถัดไป ▶", "Next ▶") else tr("โหลดหน้า ${totalLoadedPages + 1} ▶", "Load Page ${totalLoadedPages + 1} ▶")
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}

private fun formatViews(views: Long): String {
    return when {
        views >= 1_000_000 -> String.format("%.1fM views", views / 1_000_000.0)
        views >= 1_000 -> String.format("%.1fK views", views / 1_000.0)
        else -> "$views views"
    }
}
