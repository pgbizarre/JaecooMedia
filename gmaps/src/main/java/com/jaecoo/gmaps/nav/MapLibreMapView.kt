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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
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
import org.maplibre.android.maps.MapLibreMapOptions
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

    var showFavoritesDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var settingHomeMode by remember { mutableStateOf(false) }

    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        val options = MapLibreMapOptions.createFromAttributes(context).textureMode(true)
        MapView(context, options).apply {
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
    val gold = Color(0xFFFBBF24)
    val cardDark = Color(0xFF0F172A)

    // Favorites & Home Dialog
    if (showFavoritesDialog) {
        AlertDialog(
            onDismissRequest = {
                showFavoritesDialog = false
                settingHomeMode = false
            },
            containerColor = cardDark,
            title = {
                Text(
                    text = if (settingHomeMode) "ตั้งค่าตำแหน่งบ้าน (Home)" else "บ้าน & สถานที่โปรด",
                    color = gold,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val home = ui.homePlace
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, mint.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("🏠 ตำแหน่งบ้านปัจจุบัน", color = mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (home != null) {
                                Text(home.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                if (home.address.isNotBlank()) {
                                    Text(home.address, color = Color(0xFF94A3B8), fontSize = 12.5.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            showFavoritesDialog = false
                                            navController.selectAndRoute(home)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016))
                                    ) {
                                        Text("นำทางกลับบ้าน", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = { settingHomeMode = true }) {
                                        Text("เปลี่ยนบ้าน", color = cyan)
                                    }
                                }
                            } else {
                                Text("ยังไม่ได้ตั้งค่าบ้าน", color = Color(0xFF94A3B8), fontSize = 13.sp)
                                Text(
                                    "คำแนะนำ: ค้นหาบ้านของคุณ หรือจิ้มค้างบนแผนที่ตรงจุดบ้าน แล้วกด 'ตั้งเป็นบ้าน' หรือกดใช้ตำแหน่งรถตอนนี้เลยก็ได้",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.5.sp
                                )
                            }
                            if (settingHomeMode || home == null) {
                                Button(
                                    onClick = {
                                        navController.saveHome(
                                            PlaceResult(
                                                name = "บ้านของฉัน",
                                                address = String.format("%.5f, %.5f", ui.currentLat, ui.currentLon),
                                                lat = ui.currentLat,
                                                lon = ui.currentLon
                                            )
                                        )
                                        settingHomeMode = false
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                                ) {
                                    Text("ใช้พิกัดรถตอนนี้เป็นบ้าน", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Text("⭐ สถานที่โปรด (${ui.favorites.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (ui.favorites.isEmpty()) {
                        Text(
                            "ยังไม่มีรายการโปรด — ค้นหาสถานที่หรือจิ้มค้างบนแผนที่แล้วกด 'บันทึกโปรด' ได้เลย",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                            items(ui.favorites) { fav ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showFavoritesDialog = false
                                            navController.selectAndRoute(fav)
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = gold, modifier = Modifier.size(22.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(fav.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (fav.address.isNotBlank()) {
                                            Text(fav.address, color = Color(0xFF94A3B8), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(onClick = { navController.saveHome(fav) }) {
                                        Icon(Icons.Default.Home, contentDescription = "ตั้งเป็นบ้าน", tint = mint)
                                    }
                                    IconButton(onClick = { navController.removeFavorite(fav) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "ลบ", tint = Color(0xFFFDA4AF))
                                    }
                                }
                                HorizontalDivider(color = Color(0xFF1E293B))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFavoritesDialog = false
                        settingHomeMode = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                ) {
                    Text("ปิด", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Map Appearance & Car Marker Settings Dialog
    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            containerColor = cardDark,
            title = {
                Text("ตั้งค่าแผนที่ & ไอคอนรถ", color = cyan, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("โหมดสีแผนที่ (3 มิติทั้งมืดและสว่าง):", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    MapThemeMode.entries.forEach { mode ->
                        val selected = ui.themeMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) cyan.copy(alpha = 0.2f) else Color(0xFF1E293B))
                                .border(1.dp, if (selected) cyan else Color(0xFF334155), RoundedCornerShape(12.dp))
                                .clickable { navController.setThemeMode(mode) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(mode.label, color = if (selected) cyan else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (selected) Text("✓ ใช้อยู่", color = mint, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("รูปแบบตำแหน่งรถ (Current Location):", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CarMarkerStyle.entries.forEach { st ->
                            val selected = ui.carMarkerStyle == st
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) mint.copy(alpha = 0.22f) else Color(0xFF1E293B))
                                    .border(1.dp, if (selected) mint else Color(0xFF334155), RoundedCornerShape(12.dp))
                                    .clickable { navController.setCarMarkerStyle(st) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(st.label, color = if (selected) mint else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("ตัวเลือกเส้นทางนำทาง:", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (ui.avoidTolls) gold.copy(alpha = 0.22f) else Color(0xFF1E293B))
                                .border(1.dp, if (ui.avoidTolls) gold else Color(0xFF334155), RoundedCornerShape(12.dp))
                                .clickable { navController.toggleAvoidTolls() }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (ui.avoidTolls) "✓ เลี่ยงทางด่วน" else "🚫 เลี่ยงทางด่วน",
                                color = if (ui.avoidTolls) gold else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (ui.avoidFerries) gold.copy(alpha = 0.22f) else Color(0xFF1E293B))
                                .border(1.dp, if (ui.avoidFerries) gold else Color(0xFF334155), RoundedCornerShape(12.dp))
                                .clickable { navController.toggleAvoidFerries() }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (ui.avoidFerries) "✓ เลี่ยงเรือข้ามฟาก" else "⛴️ เลี่ยงเรือข้ามฟาก",
                                color = if (ui.avoidFerries) gold else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }

                    if (ui.trafficProbe.isNotBlank()) {
                        Text(
                            text = "สถานะ TomTom Traffic: ${ui.trafficProbe}",
                            color = if (ui.trafficProbe.contains("relative") || ui.trafficProbe.contains("orbis")) mint else gold,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSettingsDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                ) {
                    Text("ตกลง", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Search History Dialog
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = cardDark,
            title = {
                Text("🕘 ประวัติการค้นหา / นำทาง", color = cyan, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ui.searchHistory.isEmpty()) {
                        Text(
                            text = "ยังไม่มีประวัติการนำทาง — เมื่อคุณเลือกสถานที่นำทาง ระบบจะบันทึกไว้ที่นี่เพื่อกดไปซ้ำได้ทันที",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.5.sp
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                            items(ui.searchHistory) { h ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showHistoryDialog = false
                                            navController.selectAndRoute(h)
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.Directions, contentDescription = null, tint = cyan, modifier = Modifier.size(22.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(h.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (h.address.isNotBlank()) {
                                            Text(h.address, color = Color(0xFF94A3B8), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Text("นำทาง", color = mint, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                }
                                HorizontalDivider(color = Color(0xFF1E293B))
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (ui.searchHistory.isNotEmpty()) {
                    OutlinedButton(onClick = { navController.clearSearchHistory() }) {
                        Text("ล้างประวัติ", color = Color(0xFFFDA4AF))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showHistoryDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                ) {
                    Text("ปิด", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView }
        )

        // Top Overlay: Navigation Banner OR Search Bar + Quick Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (ui.isNavigating && ui.selectedPlace != null) {
                val dest = ui.selectedPlace!!
                val isDestFav = navController.isFavorite(dest)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, cyan.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
                    color = cardDark.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(mint.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Navigation, contentDescription = null, tint = mint, modifier = Modifier.size(30.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                val nextDistText = formatDistance(ui.distanceToNextStepMeters)
                                Text(
                                    text = if (nextDistText.isNotBlank()) "อีก $nextDistText • ${ui.activeInstruction}" else ui.activeInstruction,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 21.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${dest.name} • เหลือ ${formatDistance(ui.remainingDistanceMeters)} (${formatDuration(ui.remainingDurationSeconds)})",
                                    color = cyan,
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Favorite Destination Button right in Navigation Banner
                            OutlinedButton(
                                onClick = { navController.toggleFavorite(dest) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDestFav) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Favorite",
                                    tint = gold,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (isDestFav) "โปรดแล้ว" else "โปรด",
                                    color = gold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                )
                            }

                            Button(
                                onClick = { navController.stopNavigation() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("จบนำทาง", fontWeight = FontWeight.ExtraBold, fontSize = 16.5.sp)
                            }
                        }

                        // Row: Route Overview + Avoid Tolls + Avoid Ferries + Along-Route Quick Search
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(cyan.copy(alpha = 0.22f))
                                    .border(1.dp, cyan.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                    .clickable { navController.showRouteOverview() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text("🗺️ ภาพรวมเส้นทาง", color = cyan, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (ui.avoidTolls) gold.copy(alpha = 0.24f) else Color(0xFF1E293B))
                                    .border(1.dp, if (ui.avoidTolls) gold else Color(0xFF334155), RoundedCornerShape(999.dp))
                                    .clickable { navController.toggleAvoidTolls() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (ui.avoidTolls) "✓ เลี่ยงทางด่วน" else "🚫 เลี่ยงทางด่วน",
                                    color = if (ui.avoidTolls) gold else Color(0xFFCBD5E1),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (ui.avoidFerries) gold.copy(alpha = 0.24f) else Color(0xFF1E293B))
                                    .border(1.dp, if (ui.avoidFerries) gold else Color(0xFF334155), RoundedCornerShape(999.dp))
                                    .clickable { navController.toggleAvoidFerries() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (ui.avoidFerries) "✓ เลี่ยงเรือ" else "⛴️ เลี่ยงเรือ",
                                    color = if (ui.avoidFerries) gold else Color(0xFFCBD5E1),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            val alongRouteChips = remember {
                                listOf(
                                    "⛽ ปั๊มระหว่างทาง" to "ปั๊มน้ำมัน",
                                    "⚡ EV ระหว่างทาง" to "สถานีชาร์จ EV",
                                    "🏪 ร้านสะดวกซื้อ" to "ร้านสะดวกซื้อ",
                                    "🏥 โรงพยาบาล" to "โรงพยาบาล",
                                    "☕ คาเฟ่" to "คาเฟ่"
                                )
                            }
                            alongRouteChips.forEach { (label, kw) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF1E293B))
                                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(999.dp))
                                        .clickable { navController.searchAlongRoute(label, kw) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(label, color = Color(0xFFE2E8F0), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(18.dp)),
                    color = cardDark.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                textStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                                placeholder = {
                                    Text(
                                        text = if (ui.activeCategoryLabel != null) {
                                            "พิมพ์ชื่อสถานที่เพื่อค้นหาใหม่ (กำลังแสดง ${ui.activeCategoryLabel})..."
                                        } else {
                                            "ค้นหาสถานที่ (พิมพ์เพื่อดูรายการแนะนำ)..."
                                        },
                                        fontSize = 17.sp,
                                        color = Color(0xFF64748B)
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = cyan, modifier = Modifier.size(28.dp))
                                },
                                trailingIcon = {
                                    if (ui.searchQuery.isNotEmpty() || ui.searchResults.isNotEmpty()) {
                                        IconButton(onClick = {
                                            navController.updateSearchQuery("")
                                            navController.clearSearchResults()
                                        }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8), modifier = Modifier.size(26.dp))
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
                                shape = RoundedCornerShape(14.dp)
                            )

                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    navController.search()
                                },
                                enabled = !ui.isSearching,
                                colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E)),
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 18.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (ui.isSearching) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color(0xFF06121E), strokeWidth = 2.5.dp)
                                } else {
                                    Text("ค้นหา", fontWeight = FontWeight.ExtraBold, fontSize = 17.5.sp)
                                }
                            }
                        }

                        val categories = remember {
                            listOf(
                                "🏠 กลับบ้าน" to "__HOME__",
                                "⭐ โปรด" to "__FAVS__",
                                "🕘 ประวัติ" to "__HISTORY__",
                                "⛽ ปั๊มน้ำมัน" to "ปั๊มน้ำมัน",
                                "⚡ ชาร์จ EV" to "สถานีชาร์จ EV",
                                "🏬 ห้าง" to "ห้างสรรพสินค้า",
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            categories.forEach { (label, kw) ->
                                val isSpecial = kw == "__HOME__" || kw == "__FAVS__" || kw == "__HISTORY__"
                                val bgCol = when (kw) {
                                    "__HOME__" -> mint.copy(alpha = 0.22f)
                                    "__FAVS__" -> gold.copy(alpha = 0.22f)
                                    "__HISTORY__" -> cyan.copy(alpha = 0.18f)
                                    else -> Color(0xFF1E293B)
                                }
                                val borderCol = when (kw) {
                                    "__HOME__" -> mint.copy(alpha = 0.65f)
                                    "__FAVS__" -> gold.copy(alpha = 0.65f)
                                    "__HISTORY__" -> cyan.copy(alpha = 0.55f)
                                    else -> Color(0xFF334155)
                                }
                                val textCol = when (kw) {
                                    "__HOME__" -> mint
                                    "__FAVS__" -> gold
                                    "__HISTORY__" -> cyan
                                    else -> Color(0xFFE2E8F0)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(bgCol)
                                        .border(1.dp, borderCol, RoundedCornerShape(999.dp))
                                        .clickable {
                                            focusManager.clearFocus()
                                            when (kw) {
                                                "__HOME__" -> {
                                                    if (!navController.navigateHome()) {
                                                        settingHomeMode = true
                                                        showFavoritesDialog = true
                                                    }
                                                }
                                                "__FAVS__" -> {
                                                    settingHomeMode = false
                                                    showFavoritesDialog = true
                                                }
                                                "__HISTORY__" -> {
                                                    showHistoryDialog = true
                                                }
                                                else -> navController.searchCategory(label, kw)
                                            }
                                        }
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = textCol,
                                        fontSize = if (isSpecial) 16.sp else 15.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Autocomplete / Search Results Dropdown (works in BOTH search and navigation modes!)
            if (ui.searchResults.isNotEmpty() || !ui.searchError.isNullOrBlank()) {
                    if (ui.isDropdownExpanded) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .border(1.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                            color = cardDark.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF172033))
                                        .clickable { navController.setDropdownExpanded(false) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "พบ ${ui.searchResults.size} แห่ง (ปักหมุดสีส้มบนแผนที่แล้ว)",
                                        color = cyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text("▲ ซ่อนรายการเพื่อดูแผนที่", color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                HorizontalDivider(color = Color(0xFF1E293B))

                                if (!ui.searchError.isNullOrBlank() && ui.searchResults.isEmpty()) {
                                    Text(
                                        text = ui.searchError.orEmpty(),
                                        color = gold,
                                        fontSize = 14.sp,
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
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Default.Directions, contentDescription = null, tint = mint, modifier = Modifier.size(24.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.name,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 15.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val sub = listOf(item.distanceText(), item.address).filter { it.isNotBlank() }.joinToString(" • ")
                                                    if (sub.isNotBlank()) {
                                                        Text(
                                                            text = sub,
                                                            color = Color(0xFF94A3B8),
                                                            fontSize = 13.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                IconButton(onClick = { navController.toggleFavorite(item) }) {
                                                    Icon(
                                                        imageVector = if (navController.isFavorite(item)) Icons.Default.Star else Icons.Default.StarBorder,
                                                        contentDescription = "Favorite",
                                                        tint = gold
                                                    )
                                                }
                                                Text("นำทาง", color = cyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                            }
                                            HorizontalDivider(color = Color(0xFF1E293B))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF172033))
                                        .clickable {
                                            focusManager.clearFocus()
                                            onFallbackGoogleSearch(ui.searchQuery)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = gold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "หาไม่เจอ? กดเปิดจิ้มร้านจาก Google Maps แล้วดึงพิกัดกลับมาที่นี่",
                                        color = gold,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                }
                            }
                        }
                    } else if (ui.searchResults.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(cardDark.copy(alpha = 0.94f))
                                .border(1.dp, cyan.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                                .clickable { navController.setDropdownExpanded(true) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .align(Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "▼ แสดงรายการผลลัพธ์ (${ui.searchResults.size} จุด)",
                                color = cyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }

            // "Search this area" button when panning away from last search
            if (ui.showSearchThisArea && !ui.isNavigating) {
                Button(
                    onClick = { navController.searchInCurrentArea() },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = cyan),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ค้นหาจากพื้นที่ที่ดูอยู่ตอนนี้", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            }

            if (!ui.routeError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF451A22))
                        .border(1.dp, Color(0xFFF43F5E), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(ui.routeError.orEmpty(), color = Color(0xFFFDA4AF), fontSize = 13.5.sp)
                }
            }
        }

        // Long-Press / Pin-Tap Place Detail Card
        val inspected = ui.inspectedPlace
        if (inspected != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 16.dp)
                    .fillMaxWidth()
                    .border(1.5.dp, cyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
                color = cardDark.copy(alpha = 0.96f),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(inspected.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            val meta = listOf(inspected.distanceText(), inspected.address).filter { it.isNotBlank() }.joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(meta, color = Color(0xFF94A3B8), fontSize = 13.sp, maxLines = 2)
                            }
                        }
                        IconButton(onClick = { navController.dismissInspectedPlace() }) {
                            Icon(Icons.Default.Close, contentDescription = "ปิด", tint = Color(0xFF94A3B8))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { navController.selectAndRoute(inspected) },
                            modifier = Modifier.weight(1.3f),
                            colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("นำทางไปที่นี่", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                        OutlinedButton(
                            onClick = { navController.toggleFavorite(inspected) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = if (navController.isFavorite(inspected)) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = null,
                                tint = gold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("โปรด", color = gold, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                navController.saveHome(inspected)
                                navController.dismissInspectedPlace()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Home, contentDescription = null, tint = cyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ตั้งเป็นบ้าน", color = cyan, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        // Bottom-Left Speedometer Pill (hide when inspected card is open)
        if (ui.hasGpsFix && inspected == null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp)),
                color = cardDark.copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("${ui.speedKmh}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp)
                    Text("km/h", color = Color(0xFF94A3B8), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Bottom-Right Floating Map Controls (including Compass & N North-Up Lock)
        if (inspected == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.End
            ) {
                // Compass + N North-Up Lock Button
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(
                            2.dp,
                            if (ui.isNorthUpLocked) cyan else Color(0xFF334155),
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { navController.toggleNorthUpLock() },
                    color = cardDark.copy(alpha = 0.94f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = "เข็มทิศ",
                            tint = if (ui.isNorthUpLocked) cyan else Color(0xFFF59E0B),
                            modifier = Modifier
                                .size(28.dp)
                                .graphicsLayer { rotationZ = -ui.cameraBearing.toFloat() }
                        )
                        Text(
                            text = if (ui.isNorthUpLocked) "N ทิศเหนือ (ล็อก)" else "N ทิศเหนือ",
                            color = if (ui.isNorthUpLocked) cyan else Color(0xFFE2E8F0),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                MapFab(
                    icon = Icons.Default.Traffic,
                    label = if (ui.trafficEnabled) "รถติด: เปิด" else "รถติด: ปิด",
                    active = ui.trafficEnabled && ui.trafficAvailable,
                    activeColor = mint,
                    onClick = { navController.toggleTraffic() }
                )
                MapFab(
                    icon = Icons.Default.Bookmark,
                    label = "โปรด / บ้าน",
                    active = false,
                    activeColor = gold,
                    onClick = {
                        settingHomeMode = false
                        showFavoritesDialog = true
                    }
                )
                MapFab(
                    icon = if (ui.ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    label = null,
                    active = ui.ttsEnabled,
                    activeColor = cyan,
                    onClick = { navController.toggleTts() }
                )
                MapFab(
                    icon = Icons.Default.Tune,
                    label = null,
                    active = false,
                    activeColor = cyan,
                    onClick = { showSettingsDialog = true }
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
                2.dp,
                if (active) activeColor.copy(alpha = 0.75f) else Color(0xFF334155),
                if (label != null) RoundedCornerShape(999.dp) else CircleShape
            )
            .clickable(onClick = onClick),
        color = Color(0xFF0F172A).copy(alpha = 0.94f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (label != null) 18.dp else 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeColor else Color(0xFFE2E8F0),
                modifier = Modifier.size(28.dp)
            )
            if (label != null) {
                Text(
                    text = label,
                    color = if (active) activeColor else Color(0xFFE2E8F0),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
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
