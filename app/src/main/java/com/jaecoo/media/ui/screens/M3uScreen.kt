package com.jaecoo.media.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jaecoo.media.data.M3uChannel
import com.jaecoo.media.data.M3uProfile
import com.jaecoo.media.i18n.AppLangManager
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.ui.M3uUiState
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

@Composable
fun M3uScreen(
    uiState: M3uUiState,
    profiles: List<M3uProfile>,
    openedProfile: M3uProfile?,
    channels: List<M3uChannel>,
    categories: List<String>,
    playingChannelUrl: String?,
    onOpenProfile: (String) -> Unit,
    onCloseProfile: () -> Unit,
    onAddUrlProfile: (name: String, url: String) -> Unit,
    onUpdateProfile: (profileId: String, name: String, location: String) -> Unit,
    onRefreshProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onImportUri: (name: String?, uri: Uri) -> Unit,
    onImportLocalFile: (File) -> Unit,
    onScanLocalFiles: () -> Unit,
    onLoadDemo: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onToggleFavorite: (M3uChannel) -> Unit,
    onPlayChannel: (M3uChannel) -> Unit,
    onToggleLayoutMode: () -> Unit,
    onDismissBanner: () -> Unit,
    onShowError: (String) -> Unit
) {
    val context = LocalContext.current

    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showLocalFileDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<M3uProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<M3uProfile?>(null) }

    val getContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            showLocalFileDialog = false
            onImportUri(null, uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showLocalFileDialog = false
            onImportUri(null, uri)
        }
    }

    val readStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onScanLocalFiles()
    }

    fun launchSystemFilePickerSafely() {
        val launchedOpenDoc = runCatching {
            openDocumentLauncher.launch(arrayOf("*/*"))
        }.isSuccess
        if (launchedOpenDoc) return

        val launchedGetContent = runCatching {
            getContentLauncher.launch("*/*")
        }.isSuccess
        if (!launchedGetContent) {
            onShowError(
                AppLangManager.pick(
                    "จอรถเครื่องนี้ไม่มีตัวเลือกไฟล์ระบบ กรุณาเลือกจากรายการไฟล์ที่สแกนด้านบนแทนครับ",
                    "This head unit has no system file picker. Please pick from the scanned files above."
                )
            )
        }
    }

    fun openFilePickerSheet() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            readStorageLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        } else {
            onScanLocalFiles()
        }
        showLocalFileDialog = true
    }

    if (showAddUrlDialog) {
        ProfileUrlDialog(
            title = tr("เพิ่มโปรไฟล์ M3U ใหม่", "Add New M3U Profile"),
            initialName = "",
            initialLocation = "",
            isLocationEditable = true,
            confirmLabel = tr("บันทึกและโหลดช่อง", "Save & Load Channels"),
            onDismiss = { showAddUrlDialog = false },
            onConfirm = { name, url ->
                showAddUrlDialog = false
                onAddUrlProfile(name, url)
            }
        )
    }

    editingProfile?.let { profile ->
        ProfileUrlDialog(
            title = tr("แก้ไขโปรไฟล์", "Edit Profile"),
            initialName = profile.name,
            initialLocation = profile.location,
            isLocationEditable = !profile.isLocalFile,
            confirmLabel = tr("บันทึกการแก้ไข", "Save Changes"),
            onDismiss = { editingProfile = null },
            onConfirm = { name, url ->
                val id = profile.id
                editingProfile = null
                onUpdateProfile(id, name, url)
            }
        )
    }

    deletingProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            containerColor = SurfaceDark,
            title = { Text(tr("ลบโปรไฟล์นี้?", "Delete This Profile?"), color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr(
                        "ต้องการลบโปรไฟล์ \"${profile.name}\" ออกจากรายการหรือไม่?",
                        "Delete profile \"${profile.name}\" from your list?"
                    ),
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = profile.id
                        deletingProfile = null
                        onDeleteProfile(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed)
                ) {
                    Text(tr("ลบโปรไฟล์", "Delete"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProfile = null }) {
                    Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
                }
            }
        )
    }

    if (showLocalFileDialog) {
        LocalM3uPickerDialog(
            isScanning = uiState.isScanningFiles,
            scannedFiles = uiState.scannedFiles,
            onRescan = onScanLocalFiles,
            onPickFile = { file ->
                showLocalFileDialog = false
                onImportLocalFile(file)
            },
            onOpenSystemPicker = { launchSystemFilePickerSafely() },
            onDismiss = { showLocalFileDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Loading & status banner
        if (uiState.isImporting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AccentCyan)
                Spacer(modifier = Modifier.width(10.dp))
                Text(tr("กำลังโหลดรายการช่อง...", "Loading channels..."), color = TextSecondary, fontSize = 14.sp)
            }
        }

        val bannerText = uiState.errorMessage ?: uiState.statusMessage
        if (bannerText != null) {
            val isError = uiState.errorMessage != null
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clickable { onDismissBanner() },
                shape = RoundedCornerShape(10.dp),
                color = if (isError) Color(0xFF7F1D1D) else Color(0xFF102A3D)
            ) {
                Text(
                    text = bannerText,
                    color = if (isError) Color.White else AccentCyan,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (openedProfile == null) {
            // === PROFILE LIST VIEW ===
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { showAddUrlDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.AddLink, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("เพิ่มลิงก์ M3U", "Add M3U URL"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Button(
                    onClick = { openFilePickerSheet() },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = AccentCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("เปิดไฟล์ .m3u", "Open .m3u File"), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }

            if (profiles.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = tr("ยังไม่มีโปรไฟล์ M3U ที่บันทึกไว้", "No M3U profiles saved yet"),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = tr(
                            "เพิ่มลิงก์ M3U หรือไฟล์ .m3u เพื่อบันทึกแยกเป็นโปรไฟล์ แก้ไข/ลบ/อัปเดตได้ทุกเมื่อ",
                            "Add an M3U URL or .m3u file to save as a profile — edit, update, or delete anytime."
                        ),
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    OutlinedButton(
                        onClick = onLoadDemo,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(tr("โหลดโปรไฟล์ทดสอบระบบ (ลอง Popup ทันที)", "Load Demo Playlist (Test Popup)"), color = AccentCyan)
                    }
                    Spacer(modifier = Modifier.height(90.dp))
                }
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = tr("โปรไฟล์ M3U ของคุณ (${profiles.size})", "Your M3U Profiles (${profiles.size})"),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        M3uProfileCard(
                            profile = profile,
                            onOpen = { onOpenProfile(profile.id) },
                            onEdit = { editingProfile = profile },
                            onRefresh = { onRefreshProfile(profile.id) },
                            onDelete = { deletingProfile = profile }
                        )
                    }
                }
            }
        } else {
            // === PROFILE CHANNELS VIEW ===
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCloseProfile,
                    modifier = Modifier.height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "กลับ",
                        tint = AccentCyan
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("โปรไฟล์", "Profiles"), color = TextPrimary, fontWeight = FontWeight.Bold)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = openedProfile.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("${openedProfile.channels.size} ช่อง", "${openedProfile.channels.size} channels"),
                        color = AccentCyan,
                        fontSize = 12.sp
                    )
                }

                IconButton(
                    onClick = onToggleLayoutMode,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceElevated)
                ) {
                    Icon(
                        imageVector = if (uiState.isGridView) {
                            Icons.AutoMirrored.Filled.ViewList
                        } else {
                            Icons.Default.GridView
                        },
                        contentDescription = if (uiState.isGridView) "สลับเป็นรายการ (List)" else "สลับเป็นตาราง (Grid)",
                        tint = AccentCyan
                    )
                }

                IconButton(
                    onClick = { editingProfile = openedProfile },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceElevated)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "แก้ไขโปรไฟล์", tint = TextPrimary)
                }

                IconButton(
                    onClick = { onRefreshProfile(openedProfile.id) },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceElevated)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "อัปเดตช่อง", tint = AccentCyan)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(tr("ค้นหาชื่อช่อง หรือหมวดหมู่...", "Search channel name or category..."), color = TextSecondary) },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    val selected = cat == uiState.selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCategory(cat) },
                        label = {
                            Text(
                                text = cat,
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

            if (uiState.isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(
                        items = channels,
                        key = { it.id },
                        contentType = { "channel_grid" }
                    ) { channel ->
                        M3uChannelGridCard(
                            channel = channel,
                            isPlaying = channel.url == playingChannelUrl,
                            onClick = { onPlayChannel(channel) },
                            onToggleFavorite = { onToggleFavorite(channel) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(channels, key = { it.id }) { channel ->
                        M3uChannelCard(
                            channel = channel,
                            isPlaying = channel.url == playingChannelUrl,
                            onClick = { onPlayChannel(channel) },
                            onToggleFavorite = { onToggleFavorite(channel) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun M3uProfileCard(
    profile: M3uProfile,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
        color = SurfaceDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (profile.isLocalFile) {
                            Icons.Default.InsertDriveFile
                        } else {
                            Icons.Default.PlaylistPlay
                        },
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(
                            "${profile.channels.size} ช่อง • ${if (profile.isLocalFile) "ไฟล์ในเครื่อง" else "ลิงก์ออนไลน์"}",
                            "${profile.channels.size} ch • ${if (profile.isLocalFile) "Local File" else "Online URL"}"
                        ),
                        color = AccentCyan,
                        fontSize = 12.sp
                    )
                    Text(
                        text = profile.location,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpen,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("เข้าดูช่อง", "Open"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = tr("แก้ไข", "Edit"), tint = TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("แก้ไข", "Edit"), color = TextPrimary, fontSize = 13.sp)
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceElevated)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "อัปเดต", tint = AccentCyan, modifier = Modifier.size(18.dp))
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF3B1518))
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "ลบ", tint = YouTubeRed, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun M3uChannelGridCard(
    channel: M3uChannel,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val logoReq = remember(channel.logoUrl) {
        channel.logoUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(128)
                .allowRgb565(true)
                .crossfade(false)
                .build()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isPlaying) 2.dp else 1.dp,
                color = if (isPlaying) AccentCyan else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (isPlaying) Color(0xFF12263A) else SurfaceDark
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = channel.name.take(2).uppercase(),
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = channel.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = channel.name,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(42.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isPlaying) tr("กำลังเล่น • ${channel.group}", "Playing • ${channel.group}") else channel.group,
                    color = if (isPlaying) AccentCyan else TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(34.dp)
            ) {
                Icon(
                    imageVector = if (channel.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "ช่องโปรด",
                    tint = if (channel.isFavorite) FavoriteGold else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun M3uChannelCard(
    channel: M3uChannel,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isPlaying) 2.dp else 1.dp,
                color = if (isPlaying) AccentCyan else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (isPlaying) Color(0xFF12263A) else SurfaceDark
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Text(
                        text = channel.name.take(2).uppercase(),
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isPlaying) tr("กำลังเล่น • ${channel.group}", "Playing • ${channel.group}") else channel.group,
                    color = if (isPlaying) AccentCyan else TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (channel.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "ช่องโปรด",
                    tint = if (channel.isFavorite) FavoriteGold else TextSecondary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isPlaying) AccentCyan else SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "เล่นช่องนี้",
                    tint = if (isPlaying) Color(0xFF031525) else TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ProfileUrlDialog(
    title: String,
    initialName: String,
    initialLocation: String,
    isLocationEditable: Boolean,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var url by remember { mutableStateOf(initialLocation) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("ชื่อโปรไฟล์ (เช่น TV บ้าน, ช่องกีฬา)", "Profile name (e.g. Home TV, Sports)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isLocationEditable) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(tr("ลิงก์ .m3u / .m3u8", ".m3u / .m3u8 URL")) },
                        placeholder = { Text("https://.../playlist.m3u") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = tr("ไฟล์: $initialLocation", "File: $initialLocation"),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, url) },
                enabled = !isLocationEditable || url.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
            ) {
                Text(confirmLabel, color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("ยกเลิก", "Cancel"), color = TextSecondary)
            }
        }
    )
}

@Composable
private fun LocalM3uPickerDialog(
    isScanning: Boolean,
    scannedFiles: List<File>,
    onRescan: () -> Unit,
    onPickFile: (File) -> Unit,
    onOpenSystemPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualPath by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text(tr("เลือกไฟล์ .m3u ในเครื่อง", "Select Local .m3u File"), color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("ไฟล์ที่พบใน Download / LocalSend:", "Files found in Download / LocalSend:"),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    TextButton(onClick = onRescan) {
                        Text(tr("สแกนใหม่", "Rescan"), color = AccentCyan, fontSize = 13.sp)
                    }
                }

                if (isScanning) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AccentCyan)
                    }
                } else if (scannedFiles.isEmpty()) {
                    Text(
                        text = tr(
                            "ยังไม่พบไฟล์ .m3u ใน Download / Documents / LocalSend (อาจลองกด \"เปิดผ่านตัวเลือกไฟล์\" ด้านล่างหรือพิมพ์ Path เอง)",
                            "No .m3u files found in Download / Documents / LocalSend. Try System File Picker below or enter the path manually."
                        ),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(scannedFiles, key = { it.absolutePath }) { file ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPickFile(file) },
                                color = SurfaceElevated
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = file.name,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = file.parent ?: "",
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

                OutlinedTextField(
                    value = manualPath,
                    onValueChange = { manualPath = it },
                    label = { Text(tr("หรือพิมพ์ Path ไฟล์เอง", "Or type file path")) },
                    placeholder = { Text("/storage/emulated/0/Download/tv.m3u") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (manualPath.isNotBlank()) {
                    Button(
                        onClick = { onPickFile(File(manualPath.trim())) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(tr("เปิดจาก Path นี้", "Open from Path"), color = Color.White)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenSystemPicker,
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
            ) {
                Text(tr("ตัวเลือกไฟล์ระบบ", "System File Picker"), color = Color(0xFF031525), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("ปิด", "Close"), color = TextSecondary)
            }
        }
    )
}
