package com.jaecoo.gmaps.nav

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView

@Composable
fun MapLibreMapScreen(
    navController: MapLibreNavController,
    onFallbackGoogleSearch: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val ui by navController.ui.collectAsState()

    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                navController.attachMap(map)
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val cyan = Color(0xFF22D3EE)
    val mint = Color(0xFF10B981)
    val cardDark = Color(0xFF0F172A)

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView }
        )

        // Top Overlay: Navigation Banner OR Search Bar + Quick Categories
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (ui.isNavigating && ui.selectedPlace != null) {
                // Active Turn-by-Turn Navigation Banner
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, cyan.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
                    color = cardDark.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(mint.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, tint = mint, modifier = Modifier.size(26.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            val nextDistText = formatDistance(ui.distanceToNextStepMeters)
                            Text(
                                text = if (nextDistText.isNotBlank()) "อีก $nextDistText • ${ui.activeInstruction}" else ui.activeInstruction,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${ui.selectedPlace?.name} • เหลือ ${formatDistance(ui.remainingDistanceMeters)} (${formatDuration(ui.remainingDurationSeconds)})",
                                color = cyan,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = { navController.stopNavigation() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("จบนำทาง", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            } else {
                // Search Bar + Quick Category Chips
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp)),
                    color = cardDark.copy(alpha = 0.93f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = ui.searchQuery,
                                onValueChange = { navController.updateSearchQuery(it) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = {
                                    Text("ค้นหาสถานที่ (Longdo + OSM ฟรี)...", fontSize = 13.5.sp, color = Color(0xFF64748B))
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = cyan)
                                },
                                trailingIcon = {
                                    if (ui.searchQuery.isNotEmpty() || ui.searchResults.isNotEmpty()) {
                                        IconButton(onClick = {
                                            navController.updateSearchQuery("")
                                            navController.clearSearchResults()
                                        }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8))
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        focusManager.clearFocus()
                                        navController.search()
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
                                    navController.search()
                                },
                                enabled = !ui.isSearching,
                                colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E)),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (ui.isSearching) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF06121E), strokeWidth = 2.dp)
                                } else {
                                    Text("ค้นหา", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                            }
                        }

                        val categories = remember {
                            listOf(
                                "⛽ ปั๊มน้ำมัน" to "ปั๊มน้ำมัน",
                                "⚡ ชาร์จ EV" to "สถานีชาร์จ EV",
                                "🍽️ ร้านอาหาร" to "ร้านอาหาร",
                                "☕ คาเฟ่" to "คาเฟ่",
                                "🅿️ ที่จอดรถ" to "ที่จอดรถ",
                                "🏥 โรงพยาบาล" to "โรงพยาบาล"
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categories.forEach { (label, kw) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF1E293B))
                                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(999.dp))
                                        .clickable {
                                            focusManager.clearFocus()
                                            navController.search(kw)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(label, color = Color(0xFFE2E8F0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Search Results Dropdown
                if (ui.searchResults.isNotEmpty() || !ui.searchError.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 310.dp)
                            .border(1.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                        color = cardDark.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (!ui.searchError.isNullOrBlank() && ui.searchResults.isEmpty()) {
                                Text(
                                    text = ui.searchError.orEmpty(),
                                    color = Color(0xFFFBBF24),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            } else {
                                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                                    items(ui.searchResults) { item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    focusManager.clearFocus()
                                                    navController.selectAndRoute(item)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Default.Directions, contentDescription = null, tint = mint, modifier = Modifier.size(22.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val sub = listOf(item.distanceText(), item.address).filter { it.isNotBlank() }.joinToString(" • ")
                                                if (sub.isNotBlank()) {
                                                    Text(
                                                        text = sub,
                                                        color = Color(0xFF94A3B8),
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Text("นำทาง", color = cyan, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                        }
                                        HorizontalDivider(color = Color(0xFF1E293B))
                                    }
                                }
                            }

                            // Fallback: Pick from Google Web inside the same app
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF172033))
                                    .clickable {
                                        focusManager.clearFocus()
                                        onFallbackGoogleSearch(ui.searchQuery)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "หาไม่เจอ? กดเปิดจิ้มร้านจาก Google Maps แล้วดึงพิกัดกลับมาที่นี่",
                                    color = Color(0xFFFBBF24),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }
            }

            if (!ui.routeError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF451A22))
                        .border(1.dp, Color(0xFFF43F5E), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(ui.routeError.orEmpty(), color = Color(0xFFFDA4AF), fontSize = 12.5.sp)
                }
            }
        }

        // Bottom-Left Speedometer Pill
        if (ui.hasGpsFix) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp)),
                color = cardDark.copy(alpha = 0.9f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("${ui.speedKmh}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                    Text("km/h", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
            }
        }

        // Bottom-Right Floating Map Controls (Traffic, Style, Voice TTS, Recenter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            MapFab(
                icon = Icons.Default.Traffic,
                label = if (ui.trafficEnabled) "รถติด: เปิด" else "รถติด: ปิด",
                active = ui.trafficEnabled && ui.trafficAvailable,
                activeColor = mint,
                onClick = { navController.toggleTraffic() }
            )
            MapFab(
                icon = if (ui.ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                label = null,
                active = ui.ttsEnabled,
                activeColor = cyan,
                onClick = { navController.toggleTts() }
            )
            MapFab(
                icon = if (ui.isDarkStyle) Icons.Default.LightMode else Icons.Default.DarkMode,
                label = null,
                active = false,
                activeColor = cyan,
                onClick = { navController.toggleDarkStyle() }
            )
            MapFab(
                icon = Icons.Default.MyLocation,
                label = null,
                active = ui.followCar,
                activeColor = cyan,
                onClick = { navController.recenterOnCar() }
            )
        }
    }
}

@Composable
private fun MapFab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String?,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(if (label != null) RoundedCornerShape(999.dp) else CircleShape)
            .border(
                1.dp,
                if (active) activeColor.copy(alpha = 0.7f) else Color(0xFF334155),
                if (label != null) RoundedCornerShape(999.dp) else CircleShape
            )
            .clickable(onClick = onClick),
        color = Color(0xFF0F172A).copy(alpha = 0.92f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (label != null) 12.dp else 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeColor else Color(0xFFCBD5E1),
                modifier = Modifier.size(20.dp)
            )
            if (label != null) {
                Text(
                    text = label,
                    color = if (active) activeColor else Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun formatDistance(meters: Int): String {
    if (meters <= 0) return ""
    return if (meters >= 1000) String.format("%.1f กม.", meters / 1000.0) else "$meters ม."
}

private fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "0 นาที"
    val mins = (seconds / 60).coerceAtLeast(1)
    return if (mins >= 60) "${mins / 60} ชม. ${mins % 60} นาที" else "$mins นาที"
}
