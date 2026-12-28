package com.jaecoo.media.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jaecoo.media.data.RadioStation
import com.jaecoo.media.i18n.tr
import com.jaecoo.media.ui.RadioUiState
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary

private val RadioGreen = Color(0xFF22C55E)

@Composable
fun RadioScreen(
    uiState: RadioUiState,
    stations: List<RadioStation>,
    categories: List<String>,
    playingStreamUrl: String?,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    onRefreshStations: () -> Unit,
    onDismissBanner: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(tr("ค้นหาสถานีวิทยุ / FM / จังหวัด...", "Search radio stations / FM / province..."), color = TextSecondary) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = tr("ล้าง", "Clear"), tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = RadioGreen,
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )

            OutlinedButton(
                onClick = onRefreshStations,
                enabled = !uiState.isRefreshing,
                modifier = Modifier.height(54.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (uiState.isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = RadioGreen)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = tr("อัปเดตสถานี", "Refresh stations"), tint = RadioGreen)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("อัปเดตสถานี", "Refresh Stations"), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        val banner = uiState.errorMessage ?: uiState.statusMessage
        if (banner != null) {
            val isErr = uiState.errorMessage != null
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismissBanner() },
                shape = RoundedCornerShape(10.dp),
                color = if (isErr) Color(0xFF7F1D1D) else Color(0xFF0E2A1B)
            ) {
                Text(
                    text = banner,
                    color = if (isErr) Color.White else RadioGreen,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(categories) { category ->
                val selected = uiState.selectedCategory == category
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    modifier = Modifier.height(44.dp),
                    label = {
                        val chipText = when (category) {
                            "ทั้งหมด" -> tr("ทั้งหมด", "All")
                            "รายการโปรด" -> tr("รายการโปรด", "Favorites")
                            "เพลงสากล / ป๊อป" -> tr("เพลงสากล / ป๊อป", "Pop / Inter")
                            "เพลงไทย / ลูกทุ่ง" -> tr("เพลงไทย / ลูกทุ่ง", "Thai / Lukthung")
                            "ข่าว / ทอล์ก" -> tr("ข่าว / ทอล์ก", "News / Talk")
                            else -> category
                        }
                        Text(
                            text = chipText,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RadioGreen.copy(alpha = 0.22f),
                        selectedLabelColor = RadioGreen,
                        containerColor = SurfaceElevated,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        if (stations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = tr("ไม่พบสถานีวิทยุในหมวดนี้", "No radio stations in this category"),
                    color = TextSecondary,
                    fontSize = 16.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(
                    items = stations,
                    key = { it.id },
                    contentType = { "radio" }
                ) { station ->
                    val isPlaying = station.streamUrl == playingStreamUrl
                    RadioStationCard(
                        station = station,
                        isPlaying = isPlaying,
                        onPlay = { onPlayStation(station) },
                        onToggleFavorite = { onToggleFavorite(station.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioStationCard(
    station: RadioStation,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val logoRequest = remember(station.logoUrl) {
        station.logoUrl?.let { url ->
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
                color = if (isPlaying) RadioGreen else BorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay),
        color = if (isPlaying) Color(0xFF0E2A1B) else SurfaceDark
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
                        .size(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isPlaying) RadioGreen.copy(alpha = 0.2f) else SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.GraphicEq else Icons.Default.Radio,
                        contentDescription = null,
                        tint = if (isPlaying) RadioGreen else AccentCyan,
                        modifier = Modifier.size(30.dp)
                    )
                    if (logoRequest != null) {
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = station.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = station.name,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(42.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))

                val meta = remember(station.category, station.state, station.bitrate, station.codec) {
                    listOf(
                        station.category,
                        station.state.takeIf { it.isNotBlank() }.orEmpty(),
                        if (station.bitrate > 0) "${station.bitrate}kbps" else station.codec
                    ).filter { it.isNotBlank() }.joinToString(" • ")
                }

                Text(
                    text = meta,
                    color = if (isPlaying) RadioGreen else TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (isPlaying) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(RadioGreen)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "LIVE",
                            color = RadioGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(34.dp)
            ) {
                Icon(
                    imageVector = if (station.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "ช่องโปรด",
                    tint = if (station.isFavorite) FavoriteGold else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
