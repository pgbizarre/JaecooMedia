package com.jaecoo.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.json.JSONObject
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class StudioPalette(
    val bg: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val dot: Color
)

private val DarkStudioPalette = StudioPalette(
    bg = Color(0xFF060913),
    surface = Color(0xFF0F172A),
    surfaceStrong = Color(0xFF162038),
    border = Color(0x1EFFFFFF),
    text = Color(0xFFF8FAFC),
    muted = Color(0xFF94A3B8),
    dot = Color(0x1E94A3B8)
)

private val LightStudioPalette = StudioPalette(
    bg = Color(0xFFF4F6FB),
    surface = Color(0xFFFFFFFF),
    surfaceStrong = Color(0xFFEEF2F9),
    border = Color(0x180F172A),
    text = Color(0xFF0F172A),
    muted = Color(0xFF64748B),
    dot = Color(0x1E0F172A)
)

private val VioletAccent = Color(0xFF7C3AED)
private val IndigoAccent = Color(0xFF4F46E5)
private val CyanAccent = Color(0xFF06B6D4)
private val MintAccent = Color(0xFF10B981)
private val RoseAccent = Color(0xFFF43F5E)
private val AmberAccent = Color(0xFFF59E0B)

fun main() = application {
    val vm = remember { StudioViewModel() }
    val ui by vm.ui.collectAsState()
    val appIconPainter = remember { loadStudioLogoPainter() }

    Window(
        onCloseRequest = ::exitApplication,
        title = "JAECOO STUDIO • Standalone Wireless Provisioner",
        icon = appIconPainter,
        state = rememberWindowState(width = 1060.dp, height = 675.dp)
    ) {
        LaunchedEffect(window) {
            window.minimumSize = Dimension(880, 540)
        }
        val scheme = if (ui.isDark) {
            darkColorScheme(
                primary = VioletAccent,
                secondary = CyanAccent,
                background = DarkStudioPalette.bg,
                surface = DarkStudioPalette.surface
            )
        } else {
            lightColorScheme(
                primary = IndigoAccent,
                secondary = CyanAccent,
                background = LightStudioPalette.bg,
                surface = LightStudioPalette.surface
            )
        }
        val baseDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(baseDensity.density * 0.80f, baseDensity.fontScale)
        ) {
            MaterialTheme(colorScheme = scheme) {
                StudioRootScreen(vm, ui, appIconPainter)
            }
        }
    }
}

private fun loadStudioLogoPainter(): BitmapPainter? {
    return runCatching {
        StudioViewModel::class.java.getResourceAsStream("/icons/jaecoo-studio.png")?.use { stream ->
            BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(stream.readBytes()).toComposeImageBitmap())
        }
    }.getOrNull()
}

private fun loadPromptPayQrPainter(): BitmapPainter? {
    return runCatching {
        StudioViewModel::class.java.getResourceAsStream("/icons/qr-promptpay.png")?.use { stream ->
            BitmapPainter(
                image = org.jetbrains.skia.Image.makeFromEncoded(stream.readBytes()).toComposeImageBitmap(),
                filterQuality = FilterQuality.None
            )
        }
    }.getOrNull()
}

@Composable
private fun StudioRootScreen(vm: StudioViewModel, ui: StudioUiState, logoPainter: BitmapPainter?) {
    val p = if (ui.isDark) DarkStudioPalette else LightStudioPalette

    Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
        // Subtle ambient aurora glow behind the workspace
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alphaMult = if (ui.isDark) 0.24f else 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VioletAccent.copy(alpha = alphaMult), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.08f),
                    radius = size.width * 0.45f
                ),
                radius = size.width * 0.45f,
                center = Offset(size.width * 0.15f, size.height * 0.08f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CyanAccent.copy(alpha = alphaMult * 0.85f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.15f),
                    radius = size.width * 0.42f
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.88f, size.height * 0.15f)
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            StudioTopBar(vm, ui, p, logoPainter)

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                StudioSidebar(vm, ui, p)
                StudioCenterCanvas(vm, ui, p, modifier = Modifier.weight(1f).fillMaxHeight())
                StudioInspectorPanel(vm, ui, p)
            }
        }

        ui.statusToast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(3500)
                vm.dismissToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, CyanAccent, RoundedCornerShape(999.dp))
                    .clickable { vm.dismissToast() }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, color = Color(0xFF67E8F9), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StudioTopBar(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette, logoPainter: BitmapPainter?) {
    Surface(
        color = p.surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth().border(1.dp, p.border)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Brand
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (logoPainter != null) {
                    Image(
                        painter = logoPainter,
                        contentDescription = "J5 Media Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(VioletAccent, CyanAccent))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("J5", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("JAECOO STUDIO", color = p.text, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VioletAccent.copy(alpha = 0.2f))
                                .border(1.dp, VioletAccent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("DESKTOP APP", color = if (ui.isDark) Color(0xFFC4B5FD) else IndigoAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("Standalone Wireless Car Provisioner", color = p.muted, fontSize = 11.sp)
                }
            }

            // Prompt-style Car IP Bar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.surfaceStrong)
                    .border(1.dp, p.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = ui.ipInput,
                    onValueChange = vm::updateIp,
                    readOnly = ui.isConnected,
                    placeholder = { Text("ระบุ IP รถ เช่น 192.168.43.1 (วง Wi-Fi / Hotspot เดียวกัน)", fontSize = 13.sp, color = p.muted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = p.text,
                        unfocusedTextColor = p.text
                    ),
                    modifier = Modifier.weight(1f)
                )
                if (!ui.isConnected) {
                    OutlinedButton(
                        onClick = vm::scanWifiDevices,
                        enabled = !ui.isScanning && !ui.isBusy
                    ) {
                        Text(if (ui.isScanning) "กำลังสแกน..." else "🔍 สแกนหารถ", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = vm::connectBothChannels,
                        enabled = !ui.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = VioletAccent)
                    ) {
                        Text("เชื่อมต่อ", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MintAccent.copy(alpha = 0.16f))
                            .border(1.dp, MintAccent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("● เชื่อมต่อแล้ว", color = MintAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = vm::disconnectCar,
                        enabled = !ui.isBusy
                    ) {
                        Text("เลิกเชื่อมต่อ", color = RoseAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            // Status Badges + Theme Toggle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val adbLabel = when {
                    ui.adbOnline -> "ADB :5555"
                    ui.isConnected && ui.adbState == "unauthorized" -> "ADB รออนุญาต"
                    else -> "ADB :5555"
                }
                StatusPill(adbLabel, ui.adbOnline, p)
                StatusPill("WIFI : 8088", ui.httpOnline, p)
                OutlinedButton(onClick = vm::toggleTheme) {
                    Text(if (ui.isDark) "☀" else "🌙", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, online: Boolean, p: StudioPalette) {
    val bg = if (online) MintAccent.copy(alpha = 0.14f) else p.surfaceStrong
    val bd = if (online) MintAccent.copy(alpha = 0.45f) else p.border
    val dotColor = if (online) MintAccent else p.muted
    val txtColor = if (online) MintAccent else p.muted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, bd, RoundedCornerShape(999.dp))
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Text(label, color = txtColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StudioSidebar(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    var showCoffeeDialog by remember { mutableStateOf(false) }
    val qrPainter = remember { loadPromptPayQrPainter() }

    if (showCoffeeDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCoffeeDialog = false },
            containerColor = p.surface,
            title = null,
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AmberAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.LocalCafe,
                                contentDescription = null,
                                tint = AmberAccent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column {
                            Text("Buy Me a Coffee", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("เลี้ยงกาแฟผู้พัฒนา Jaecoo Studio", color = p.muted, fontSize = 11.5.sp)
                        }
                    }

                    // Minimal Crisp PromptPay QR Frame
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (qrPainter != null) {
                            Image(
                                painter = qrPainter,
                                contentDescription = "PromptPay QR Code",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(185.dp)
                            )
                        } else {
                            Text("ไม่พบไฟล์ QR PromptPay", color = Color(0xFF0F172A), fontSize = 12.sp)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF0EA5E9).copy(alpha = 0.14f))
                            .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "PromptPay QR • สแกนผ่านแอปธนาคาร",
                            color = if (ui.isDark) Color(0xFF7DD3FC) else Color(0xFF0369A1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "ขอบคุณทุกการสนับสนุนครับ ♥",
                        color = p.muted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showCoffeeDialog = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("ปิด", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .width(225.dp)
            .fillMaxHeight()
            .background(p.surface.copy(alpha = 0.65f))
            .border(1.dp, p.border)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("WORKSPACE", color = p.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp, 6.dp))
        StudioPane.entries.forEach { pane ->
            val active = ui.activePane == pane
            val bg = if (active) {
                Brush.horizontalGradient(listOf(VioletAccent.copy(alpha = 0.24f), CyanAccent.copy(alpha = 0.12f)))
            } else {
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
            }
            val border = if (active) VioletAccent.copy(alpha = 0.55f) else Color.Transparent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .clickable { vm.selectPane(pane) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(pane.iconLabel, fontSize = 14.sp)
                Text(
                    pane.title,
                    color = if (active) p.text else p.muted,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(p.surfaceStrong)
                .border(1.dp, p.border, RoundedCornerShape(14.dp))
                .padding(11.dp)
        ) {
            Text("ไม่ต้องใช้สาย USB", color = p.text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(
                "ต่อคอมพ์และจอรถใน Wi-Fi / Hotspot วงเดียวกัน แล้วกดสแกนหารถได้ทันที",
                color = p.muted,
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            )
        }

        // Minimal Buy Me a Coffee button (Bottom-Left Sidebar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            AmberAccent.copy(alpha = if (ui.isDark) 0.12f else 0.10f),
                            RoseAccent.copy(alpha = if (ui.isDark) 0.06f else 0.04f)
                        )
                    )
                )
                .border(1.dp, AmberAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .clickable { showCoffeeDialog = true }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(AmberAccent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalCafe,
                    contentDescription = "Buy Me a Coffee",
                    tint = if (ui.isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Buy Me a Coffee",
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    "เลี้ยงกาแฟ",
                    color = p.muted,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioCenterCanvas(
    vm: StudioViewModel,
    ui: StudioUiState,
    p: StudioPalette,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // Dot-grid studio background
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 22.dp.toPx()
            var x = step
            while (x < size.width) {
                var y = step
                while (y < size.height) {
                    drawCircle(color = p.dot, radius = 1.2f, center = Offset(x, y))
                    y += step
                }
                x += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (ui.discovered.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.discovered.forEach { hit ->
                        val tags = listOfNotNull(
                            if (hit.adbOpen()) "ADB" else null,
                            if (hit.httpOpen()) "JaecooMedia" else null
                        ).joinToString("+")
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CyanAccent.copy(alpha = 0.14f))
                                .border(1.dp, CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .clickable { vm.pickScannedDevice(hit.ip()) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("🚘 ${hit.ip()} ($tags)", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (!ui.isConnected) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AmberAccent.copy(alpha = 0.14f))
                        .border(1.dp, AmberAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("⚠", fontSize = 16.sp)
                    Text(
                        "ยังไม่ได้เชื่อมต่อรถ — กรุณากด \"สแกนหารถ\" หรือระบุ IP แล้วกด \"เชื่อมต่อ\" ด้านบนก่อน จึงจะสั่งงานปุ่มต่างๆ ได้ (สามารถเลื่อนดูแท็บด้านซ้ายได้)",
                        color = if (ui.isDark) Color(0xFFFDE68A) else Color(0xFF92400E),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            when (ui.activePane) {
                StudioPane.OVERVIEW -> OverviewPane(vm, ui, p)
                StudioPane.SERVICE -> ServicePane(vm, ui, p)
                StudioPane.MEDIA -> MediaPane(vm, ui, p)
                StudioPane.ANDROID -> AndroidCompanionPane(vm, ui, p)
                StudioPane.TERMINAL -> TerminalPane(vm, ui, p)
            }
        }
    }
}

@Composable
private fun OverviewPane(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Wireless Head-Unit Studio", color = p.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("ติดตั้งแอป ตั้งสิทธิ์ Device Owner และสำรองข้อมูลเข้าศูนย์ผ่าน Wi-Fi ในหน้าเดียว", color = p.muted, fontSize = 13.sp)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = vm::deployAllInOne,
                enabled = ui.isConnected && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
            ) {
                Text("🚀 ติดตั้งครบชุดอัตโนมัติ*", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
        Text(
            "* ติดตั้งครบชุดอัตโนมัติ: (1) เชื่อม Wi-Fi ADB :5555  •  (2) ติดตั้ง JaecooMedia APK ล่าสุด  •  (3) ตั้งสิทธิ์ Device Owner + Overlay + Usage Stats + Battery Whitelist  •  (4) เปิดแอป JaecooMedia บนจอรถ (ไม่แก้ไขหรือลบแอปเดิมของรถ)",
            color = p.muted,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
    }

    DeployProgressCard(vm, ui, p)

    // Connected 5-step pipeline
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PipelineNode("STEP 01", "Wi-Fi Discovery", if (ui.isConnected) ui.ipInput else "รอเชื่อมต่อ", ui.isConnected, p, Modifier.weight(1f))
        PipelineNode("STEP 02", "ADB Over TCP", if (ui.adbOnline) "Connected" else "พอร์ต 5555", ui.adbOnline, p, Modifier.weight(1f))
        PipelineNode("STEP 03", "Deploy APK", ui.jaecooVersion.ifBlank { if (ui.httpOnline) "Online" else "JaecooMedia" }, ui.jaecooVersion.isNotBlank() || ui.httpOnline, p, Modifier.weight(1f))
        PipelineNode("STEP 04", "Device Owner", if (ui.isDirectOwner) "Direct ✓" else "dpm & Grants", ui.isDirectOwner, p, Modifier.weight(1f))
        PipelineNode("STEP 05", "Live Control", if (ui.httpOnline) "Online :8088" else "API :8088", ui.httpOnline, p, Modifier.weight(1f))
    }

    // Split Preview + Utility (Left) & Bento Actions (Right)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
        Column(
            modifier = Modifier.width(290.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Portrait Head-Unit Mockup
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF070B15))))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("JAECOO J5 • LIVE", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (ui.isConnected) "● ONLINE • เชื่อมต่อแล้ว" else "● OFFLINE",
                        color = if (ui.isConnected) MintAccent else Color(0xFF64748B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(VioletAccent.copy(alpha = 0.4f), CyanAccent.copy(alpha = 0.4f))))
                            .border(1.dp, if (ui.isConnected) MintAccent.copy(alpha = 0.7f) else VioletAccent.copy(alpha = 0.6f), RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("🚘", fontSize = 30.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (ui.isConnected) ui.carModel.ifBlank { "Jaecoo Head Unit (${ui.ipInput})" } else "ยังไม่ได้เชื่อมต่อรถ",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            !ui.isConnected -> "ใส่ IP ด้านบนหรือกด สแกนหารถ"
                            ui.carSdk.isNotBlank() -> "Android SDK ${ui.carSdk} • ${ui.ipInput} • เชื่อมต่อแล้ว"
                            else -> "${ui.ipInput} • เชื่อมต่อผ่าน WIFI : 8088 แล้ว"
                        },
                        color = if (ui.isConnected) MintAccent else Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "JaecooMedia: ${ui.jaecooVersion.ifBlank { if (ui.httpOnline) "Online" else "-" }}",
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.sp
                    )
                    Text("Owner: ${if (ui.isDirectOwner) "Direct ✓" else "None"} • Apps: ${ui.svcApps.size}", color = Color(0xFF67E8F9), fontSize = 11.sp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x16FFFFFF))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("❄ 24.0°C", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                    Text("STANDALONE", color = Color(0xFF94A3B8), fontSize = 10.sp)
                    Text("24.0°C ❄", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                }
            }

            // Utility Card (moved from One-Click Install + Wi-Fi settings trigger)
            GlassCard(p, Modifier.fillMaxWidth()) {
                Text("UTILITY", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("สั่งเปิดแอป / หน้าโฮม / Wi-Fi รถ", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("สั่งเปิดแอป JaecooMedia กลับหน้าโฮม หรือเปิดหน้าเลือก Wi-Fi บนจอรถทันที", color = p.muted, fontSize = 11.5.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.runShell("am start -n com.jaecoo.media/.MainActivity") },
                        enabled = ui.isConnected && !ui.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("▶ เปิดแอป", fontSize = 12.sp, maxLines = 1, softWrap = false) }
                    OutlinedButton(
                        onClick = { vm.runShell("input keyevent 3") },
                        enabled = ui.isConnected && !ui.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("🏠 โฮมรถ", fontSize = 12.sp, maxLines = 1, softWrap = false) }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = vm::openCarWifiSettings,
                    enabled = ui.isConnected && !ui.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("📶 เปิดหน้าเลือก Wi-Fi บนรถ", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
            }
        }

        // Right Bento Cards
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GlassCard(p, Modifier.weight(1f)) {
                    Text("CHANNEL A • ADB :5555", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("ลง JaecooMedia ทันที", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("ส่ง APK ที่ฝังในตัวแอปติดตั้งเข้าจอรถผ่าน Wi-Fi ADB", color = p.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { vm.installBundled("media") },
                        enabled = ui.isConnected && !ui.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = VioletAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("📦 ติดตั้ง JaecooMedia", maxLines = 1, softWrap = false) }
                }

                GlassCard(p, Modifier.weight(1f)) {
                    Text("ADMIN • DEVICE OWNER", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("ตั้ง Device Owner & สิทธิ์", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("รัน dpm set-device-owner + Overlay + Usage Stats", color = p.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = vm::provisionDeviceOwner,
                        enabled = ui.isConnected && !ui.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("🛡 ตั้ง Device Owner", maxLines = 1, softWrap = false) }
                }
            }

            GlassCard(p, Modifier.fillMaxWidth()) {
                Text("CUSTOM APK DEPLOY", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("ติดตั้งไฟล์ .APK อื่นๆ บนคอมพ์ผ่าน Wi-Fi", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("เลือกไฟล์ .apk จากเครื่อง Mac / Windows เพื่อติดตั้งลงจอรถอัตโนมัติ (adb install -r -g)", color = p.muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val file = pickLocalFile("เลือกไฟล์ .apk ที่ต้องการติดตั้ง", ".apk")
                        if (file != null) vm.installCustomApk(file)
                    },
                    enabled = ui.isConnected && !ui.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoAccent),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("📂 เลือกไฟล์ .apk จากเครื่องเพื่อติดตั้ง", maxLines = 1, softWrap = false) }
            }
        }
    }
}

@Composable
private fun DeployProgressCard(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    if (!ui.deployActive && ui.deployResultMsg == null && ui.deployStepNotes.isEmpty()) return

    val accent = when {
        ui.deployActive -> CyanAccent
        ui.deployIsError -> RoseAccent
        else -> MintAccent
    }
    GlassCard(p, Modifier.fillMaxWidth(), borderColor = accent.copy(alpha = 0.7f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (ui.deployActive) ui.deployTitle else ui.deployResultMsg.orEmpty(),
                    color = accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                if (ui.deployActive && ui.deployDetail.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(ui.deployDetail, color = p.muted, fontSize = 12.sp)
                }
            }
            if (!ui.deployActive) {
                OutlinedButton(
                    onClick = vm::dismissDeployResult,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("ปิด", fontSize = 11.sp) }
            } else {
                Text(
                    "${(ui.deployPercent * 100).toInt()}%",
                    color = CyanAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (ui.deployActive) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ui.deployPercent.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp)),
                color = CyanAccent,
                trackColor = p.surfaceStrong
            )
        }

        if (ui.deployStepNotes.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ui.deployStepNotes.forEach { note ->
                    val noteColor = when {
                        note.startsWith("✓") -> MintAccent
                        note.startsWith("✗") -> RoseAccent
                        note.startsWith("⚠") -> AmberAccent
                        else -> CyanAccent
                    }
                    Text(note, color = noteColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun PipelineNode(step: String, title: String, state: String, done: Boolean, p: StudioPalette, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (done) MintAccent.copy(alpha = 0.1f) else p.surface)
            .border(1.dp, if (done) MintAccent.copy(alpha = 0.5f) else p.border, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text(step, color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(title, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(state, color = p.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ServicePane(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    var showFactoryResetConfirm by remember { mutableStateOf(false) }
    var confirmUninstallApp by remember { mutableStateOf<SvcAppItem?>(null) }

    confirmUninstallApp?.let { targetApp ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmUninstallApp = null },
            containerColor = p.surface,
            title = {
                Text("ยืนยันถอนการติดตั้งแอป?", color = p.text, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "ต้องการถอนการติดตั้ง ${targetApp.label} (${targetApp.packageName}) ออกจากจอรถหรือไม่?",
                        color = p.muted,
                        fontSize = 13.sp
                    )
                    if (targetApp.isCoreApp) {
                        Text(
                            "⚠ เป็นแอปหลัก (Dhizuku) — หาก JaecooMedia ใช้ Dhizuku ควบคุมอยู่ แนะนำเก็บไว้หรือใช้ปุ่ม 'คืนรถเดิม 100%' แทน",
                            color = RoseAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmUninstallApp = null
                        vm.uninstallSingleCarApp(targetApp)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAccent, contentColor = Color.White)
                ) { Text("ถอนการติดตั้ง", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmUninstallApp = null }) { Text("ยกเลิก") }
            }
        )
    }

    if (showFactoryResetConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showFactoryResetConfirm = false },
            containerColor = p.surface,
            title = {
                Text("ยืนยันคืนรถเดิม 100% ก่อนเข้าศูนย์?", color = p.text, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "ระบบจะดำเนินการตามลำดับ:\n" +
                        "1. สำรองแอปที่เลือก + ตั้งค่าทั้งหมด แล้วดาวน์โหลดไฟล์ .zip ลงคอมพ์ให้ก่อน\n" +
                        "2. เปิดแสดงแอปที่เคยซ่อนไว้ทั้งหมด (รวมถึงแอประบบเดิม)\n" +
                        "3. ลบเฉพาะแอปเสริมที่ติดตั้งเพิ่ม + ล้างสิทธิ์ Device Owner (ไม่ลบแอปเดิมของตัวรถ)\n" +
                        "4. ลบ Dhizuku และ JaecooMedia ออกจากจอรถเพื่อกลับสภาพเดิมจากโรงงาน\n\n" +
                        "หลังรับรถจากศูนย์ สามารถกด \"🚀 คืนค่าครบชุดจาก .zip\" เพื่อติดตั้งทุกอย่างกลับมาได้ในปุ่มเดียวครับ",
                    color = p.muted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFactoryResetConfirm = false
                        val dir = if (ui.svcAutoBackup && ui.httpOnline) {
                            pickLocalDirectory("เลือกโฟลเดอร์เก็บไฟล์สำรอง .zip บนคอมพ์ก่อนล้างรถ (หรือ Cancel เพื่อข้าม)")
                        } else null
                        vm.factoryResetCarToStock(dir)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAccent)
                ) { Text("ยืนยันล้างคืนรถเดิม", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showFactoryResetConfirm = false }) { Text("ยกเลิก") }
            }
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("Service Center Vault", color = p.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text("สำรองแอป & ตั้งค่าเป็น .zip ซ่อน/ลบก่อนเข้าศูนย์ และกู้คืนกลับ 100%", color = p.muted, fontSize = 13.sp)
        }
        OutlinedButton(onClick = vm::refreshServiceStatus, enabled = ui.isConnected && !ui.svcBusy) { Text("🔄 รีเฟรชสถานะ", maxLines = 1, softWrap = false) }
    }

    // Progress Banner (Transfer % OR Car Service busy progress)
    if (ui.transferText != null || (ui.svcBusy && ui.svcProgressText != null)) {
        GlassCard(p, Modifier.fillMaxWidth(), borderColor = CyanAccent) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(ui.transferText ?: ui.svcProgressText.orEmpty(), color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (ui.isUploadingZip) {
                    OutlinedButton(onClick = vm::cancelZipUpload) { Text("ยกเลิก", color = RoseAccent, fontSize = 12.sp) }
                }
            }
            ui.transferPercent?.let { pct ->
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = CyanAccent,
                    trackColor = p.surfaceStrong
                )
            }
        }
    }

    if (!ui.svcBusy && (ui.svcErrorMsg != null || ui.svcStatusMsg != null)) {
        val isErr = ui.svcErrorMsg != null
        GlassCard(p, Modifier.fillMaxWidth(), borderColor = if (isErr) RoseAccent else MintAccent) {
            Text(ui.svcErrorMsg ?: ui.svcStatusMsg.orEmpty(), color = if (isErr) RoseAccent else MintAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(p, Modifier.weight(1f)) {
            Text("1. EXPORT BACKUP", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("สำรองแอปที่เลือก (.zip)", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            val latestDesc = if (ui.svcLatestBackupName.isNotBlank()) {
                val mb = String.format(Locale.US, "%.1f", ui.svcLatestBackupSizeBytes / (1024.0 * 1024.0))
                "ล่าสุด: ${ui.svcLatestBackupName} (${ui.svcLatestBackupCount} แอป • $mb MB)"
            } else {
                "ยังไม่มีไฟล์สำรองบนรถ"
            }
            Text(latestDesc, color = p.muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = vm::triggerServiceBackup,
                    enabled = ui.isConnected && !ui.svcBusy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("📦 สำรองไฟล์", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        val dir = pickLocalDirectory("เลือกโฟลเดอร์สำหรับบันทึกไฟล์สำรอง .zip")
                        if (dir != null) vm.downloadLatestBackupToComputer(dir)
                    },
                    enabled = ui.isConnected && ui.svcLatestBackupName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("⬇ โหลด .zip ลงคอมพ์", fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
            }
        }

        GlassCard(p, Modifier.weight(1f)) {
            Text("2. CLEAN BEFORE SERVICE", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("เตรียมรถเข้าศูนย์", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = ui.isConnected) { vm.setSvcAutoBackup(!ui.svcAutoBackup) }) {
                Checkbox(checked = ui.svcAutoBackup, onCheckedChange = vm::setSvcAutoBackup, enabled = ui.isConnected)
                Text("สำรอง .zip อัตโนมัติก่อนซ่อน/ลบ", color = p.muted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.cleanForService("hide") },
                    enabled = ui.isConnected && !ui.svcBusy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("👁 ซ่อนแอป", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = { vm.cleanForService("uninstall") },
                    enabled = ui.isConnected && !ui.svcBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAccent),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("🗑 ลบแอปเสริม", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { showFactoryResetConfirm = true },
                enabled = ui.isConnected && !ui.isBusy && !ui.svcBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF991B1B),
                    contentColor = Color.White,
                    disabledContainerColor = Color(0x55991B1B),
                    disabledContentColor = Color(0xAAFFFFFF)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "🔄 คืนรถเดิม 100%\n(ลบทุกแอปเสริม + JaecooMedia + Dhizuku)",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
            }
        }
    }

    GlassCard(p, Modifier.fillMaxWidth()) {
        Text("3. RESTORE AFTER SERVICE", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text("คืนค่ากลับหลังรับรถจากศูนย์", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val file = pickLocalFile("เลือกไฟล์สำรอง .zip เพื่อคืนค่ารถกลับครบชุด", ".zip")
                if (file != null) vm.fullRestoreFromZipAfterService(file)
            },
            enabled = ui.isConnected && ui.adbOnline && !ui.isBusy && !ui.isUploadingZip,
            colors = ButtonDefaults.buttonColors(containerColor = VioletAccent),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "🚀 คืนค่าครบชุดจาก .zip (หลังรับรถเดิม: ลง JaecooMedia + ตั้ง Owner + กู้ทุกแอป)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val file = pickLocalFile("เลือกไฟล์สำรอง .zip จากคอมพิวเตอร์", ".zip")
                    if (file != null) vm.uploadBackupZip(file)
                },
                enabled = ui.isConnected && ui.httpOnline && !ui.isUploadingZip,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) { Text("📤 อัปโหลด .zip คืนค่า (%)", fontSize = 11.5.sp, maxLines = 1, softWrap = false) }

            Button(
                onClick = vm::restoreHiddenApps,
                enabled = ui.isConnected && !ui.svcBusy,
                colors = ButtonDefaults.buttonColors(containerColor = MintAccent),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) { Text("🔓 เลิกซ่อนทั้งหมด", fontSize = 11.5.sp, maxLines = 1, softWrap = false) }

            OutlinedButton(
                onClick = vm::restoreLocalBackup,
                enabled = ui.isConnected && !ui.svcBusy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) { Text("📲 คืนจากไฟล์ล่าสุดบนรถ", fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
        }
    }

    GlassCard(p, Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("เลือกแอปที่จะสำรอง / จัดการ (${ui.svcSelectedPkgs.size}/${ui.svcApps.size})", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.selectAllSvc(true) }, enabled = ui.isConnected) { Text("เลือกทั้งหมด", fontSize = 12.sp, maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = { vm.selectAllSvc(false) }, enabled = ui.isConnected) { Text("ล้างทั้งหมด", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (ui.svcApps.isEmpty()) {
            Text("เชื่อมต่อรถผ่าน WIFI : 8088 ก่อนเพื่อดึงรายชื่อแอป", color = p.muted, fontSize = 12.sp)
        } else {
            ui.svcApps.forEach { app ->
                val checked = app.packageName in ui.svcSelectedPkgs
                val rowBg = when {
                    app.isCoreApp && ui.isDark -> Color(0x28F43F5E)
                    app.isCoreApp -> Color(0x18F43F5E)
                    else -> p.surfaceStrong
                }
                val rowBorder = if (app.isCoreApp) RoseAccent.copy(alpha = 0.50f) else p.border
                val titleColor = when {
                    app.isCoreApp && ui.isDark -> Color(0xFFFECDD3)
                    app.isCoreApp -> Color(0xFFBE123C)
                    else -> p.text
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(rowBg)
                        .border(1.dp, rowBorder, RoundedCornerShape(10.dp))
                        .clickable { vm.toggleSvcPackage(app.packageName) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { vm.toggleSvcPackage(app.packageName) },
                        colors = if (app.isCoreApp) {
                            CheckboxDefaults.colors(checkedColor = RoseAccent, checkmarkColor = Color.White)
                        } else {
                            CheckboxDefaults.colors()
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                app.label + if (app.isHidden) " (ซ่อนอยู่)" else "",
                                color = titleColor,
                                fontSize = 13.sp,
                                fontWeight = if (app.isCoreApp) FontWeight.Bold else FontWeight.SemiBold
                            )
                            if (app.isCoreApp) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(RoseAccent.copy(alpha = 0.22f))
                                        .border(1.dp, RoseAccent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        "แอปหลัก",
                                        color = if (ui.isDark) Color(0xFFFDA4AF) else Color(0xFFBE123C),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Text(
                            "${app.packageName} • ${if (app.sizeMb > 0.0) String.format(Locale.US, "%.1f MB", app.sizeMb) else "Core App"}",
                            color = if (app.isCoreApp && ui.isDark) Color(0xFFFDA4AF).copy(alpha = 0.85f) else p.muted,
                            fontSize = 11.sp
                        )
                    }
                    if (app.packageName == "com.jaecoo.media") {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(RoseAccent.copy(alpha = 0.14f))
                                .border(1.dp, RoseAccent.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "🔒 ป้องกันแอปหลัก",
                                color = if (ui.isDark) Color(0xFFFDA4AF) else Color(0xFFBE123C),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { vm.forceStopCarApp(app) },
                                enabled = ui.isConnected && !ui.svcBusy,
                                border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AmberAccent.copy(alpha = if (ui.isDark) 0.12f else 0.08f)
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "⏹ Force Quit",
                                    color = if (ui.isDark) Color(0xFFFCD34D) else Color(0xFFB45309),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            OutlinedButton(
                                onClick = { confirmUninstallApp = app },
                                enabled = ui.isConnected && !ui.svcBusy,
                                border = BorderStroke(1.dp, RoseAccent.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = RoseAccent.copy(alpha = if (ui.isDark) 0.14f else 0.08f)
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "🗑 Uninstall",
                                    color = if (ui.isDark) Color(0xFFFDA4AF) else Color(0xFFBE123C),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaPane(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    var m3uName by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var editingProfile by remember { mutableStateOf<M3uProfileItem?>(null) }
    var editName by remember { mutableStateOf("") }
    var editLocation by remember { mutableStateOf("") }

    editingProfile?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editingProfile = null },
            containerColor = p.surface,
            title = {
                Text("แก้ไขโปรไฟล์ M3U", color = p.text, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("ชื่อโปรไฟล์") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!target.isLocalFile) {
                        OutlinedTextField(
                            value = editLocation,
                            onValueChange = { editLocation = it },
                            label = { Text("ลิงก์ .m3u / .m3u8") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "หากเปลี่ยนลิงก์ URL ระบบจะดาวน์โหลดรายการช่องใหม่ให้อัตโนมัติ",
                            color = p.muted,
                            fontSize = 11.5.sp
                        )
                    } else if (target.location.isNotBlank()) {
                        Text(
                            "โปรไฟล์ไฟล์ในเครื่อง: ${target.location}",
                            color = p.muted,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nextLoc = if (target.isLocalFile) target.location else editLocation
                        editingProfile = null
                        vm.updateM3uProfile(target.id, editName, nextLoc)
                    },
                    enabled = editName.isNotBlank() && (target.isLocalFile || editLocation.isNotBlank()),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
                ) { Text("บันทึกการแก้ไข", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingProfile = null }) { Text("ยกเลิก") }
            }
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("Media & M3U Deck", color = p.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            Text("ควบคุมการเล่น เพิ่มลิงก์/ไฟล์ M3U และดูรายการโปรไฟล์ที่มีอยู่บนรถ", color = p.muted, fontSize = 13.sp)
        }
        OutlinedButton(onClick = vm::refreshMediaState, enabled = ui.isConnected) {
            Text("🔄 รีเฟรช", maxLines = 1, softWrap = false)
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(p, Modifier.weight(1f)) {
            Text("PLAYBACK CONTROLS", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(ui.nowTitle, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ui.nowSubtitle, color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.carMediaPost("/api/player/seek", JSONObject().put("deltaMs", -10000)) },
                    enabled = ui.isConnected,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("-10วิ", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                Button(
                    onClick = { vm.carMediaPost("/api/player/toggle") },
                    enabled = ui.isConnected,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) { Text("⏯ เล่น/หยุด", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { vm.carMediaPost("/api/player/seek", JSONObject().put("deltaMs", 10000)) },
                    enabled = ui.isConnected,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("+10วิ", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                Button(
                    onClick = { vm.carMediaPost("/api/player/popup") },
                    enabled = ui.isConnected,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("Popup", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                Button(
                    onClick = { vm.carMediaPost("/api/player/stop") },
                    enabled = ui.isConnected,
                    colors = ButtonDefaults.buttonColors(containerColor = RoseAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("ปิด", maxLines = 1, softWrap = false, fontSize = 12.sp) }
            }
        }

        GlassCard(p, Modifier.weight(1f)) {
            Text("M3U PLAYLIST INJECTOR", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("เพิ่มลิงก์หรือไฟล์ M3U ให้รถ", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = m3uName,
                onValueChange = { m3uName = it },
                enabled = ui.isConnected,
                label = { Text("ชื่อโปรไฟล์ (เช่น ทีวีไทย)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = m3uUrl,
                onValueChange = { m3uUrl = it },
                enabled = ui.isConnected,
                label = { Text("ลิงก์ .m3u / .m3u8") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.pushM3uProfile(m3uName, m3uUrl) },
                    enabled = ui.isConnected,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                    modifier = Modifier.weight(1f)
                ) { Text("+ เพิ่มลิงก์ M3U", maxLines = 1, softWrap = false, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = {
                        val file = pickLocalFile("เลือกไฟล์ .m3u / .m3u8", ".m3u", ".m3u8")
                            ?: return@OutlinedButton
                        vm.importM3uFile(m3uName, file)
                    },
                    enabled = ui.isConnected
                ) { Text("📂 นำเข้าไฟล์", maxLines = 1, softWrap = false, fontSize = 12.sp) }
            }
        }
    }

    // Existing M3U Profiles on Car
    GlassCard(p, Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("EXISTING M3U PROFILES ON CAR", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("โปรไฟล์ M3U ที่มีอยู่บนรถ (${ui.m3uProfiles.size} โปรไฟล์)", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = vm::refreshMediaState, enabled = ui.isConnected) {
                Text("🔄 ดึงรายชื่อล่าสุด", fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            !ui.isConnected -> {
                Text("ยังไม่ได้เชื่อมต่อรถ — กดเชื่อมต่อรถก่อนเพื่อดูรายชื่อโปรไฟล์ M3U บนรถ", color = p.muted, fontSize = 12.5.sp)
            }
            ui.m3uProfiles.isEmpty() -> {
                Text("ยังไม่มีโปรไฟล์ M3U ใน JaecooMedia บนรถ", color = p.muted, fontSize = 12.5.sp)
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.m3uProfiles.forEach { prof ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.surfaceStrong)
                                .border(1.dp, p.border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("📺 ${prof.name}", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(CyanAccent.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("${prof.channelCount} ช่อง", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(VioletAccent.copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            if (prof.isLocalFile) "ไฟล์ในเครื่อง" else "URL",
                                            color = if (ui.isDark) Color(0xFFC4B5FD) else IndigoAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (prof.location.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(prof.location, color = p.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    editName = prof.name
                                    editLocation = prof.location
                                    editingProfile = prof
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) { Text("✏ แก้ไข", color = CyanAccent, fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
                            if (!prof.isLocalFile) {
                                OutlinedButton(
                                    onClick = { vm.refreshM3uProfile(prof.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) { Text("🔄 อัปเดต", fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
                            }
                            OutlinedButton(
                                onClick = { vm.deleteM3uProfile(prof.id) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) { Text("🗑 ลบ", color = RoseAccent, fontSize = 11.5.sp, maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidCompanionPane(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    Text("ติดตั้งจากโทรศัพท์ Android", color = p.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
    Text("ใช้แอป JaecooInstaller บนมือถือ Android ต่อ Hotspot กับรถเพื่อลงแอปและตั้ง Device Owner โดยไม่ต้องมีคอมพ์", color = p.muted, fontSize = 13.sp)

    GlassCard(p, Modifier.fillMaxWidth()) {
        Text("ANDROID COMPANION APK", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text("JaecooInstaller-v1.0.1.apk (ฝัง JaecooMedia ไว้ในตัวแล้ว)", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "1. กดบันทึกไฟล์ JaecooInstaller.apk ลงคอมพ์แล้วส่งเข้ามือถือ Android (หรือส่งเข้าอุปกรณ์ผ่าน Wi-Fi ADB)\n" +
                "2. เปิด Hotspot จากมือถือ Android ให้จอรถเชื่อมต่อ\n" +
                "3. เปิดแอป Jaecoo Installer → สแกนหาจอรถ → กดติดตั้งครบชุดอัตโนมัติ",
            color = p.muted,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val dir = pickLocalDirectory("เลือกโฟลเดอร์สำหรับบันทึก JaecooInstaller.apk")
                    if (dir != null) vm.exportCompanionApkTo(File(dir, "JaecooInstaller-v1.0.1.apk"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = VioletAccent)
            ) { Text("💾 บันทึก JaecooInstaller.apk ลงเครื่อง") }
            Button(
                onClick = { vm.installBundled("installer") },
                enabled = ui.isConnected && !ui.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
            ) { Text("📲 ส่งเข้าอุปกรณ์ที่เชื่อมอยู่ (:5555)", maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun TerminalPane(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    var cmdInput by remember { mutableStateOf("") }
    Text("Wireless ADB Shell", color = p.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
    Text("ส่งคำสั่ง shell ไปยังจอรถผ่าน Wi-Fi ADB (:5555)", color = p.muted, fontSize = 13.sp)

    GlassCard(p, Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                enabled = ui.isConnected,
                placeholder = { Text("เช่น pm list packages -3 หรือ dpm set-device-owner ...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { vm.runShell(cmdInput) }, enabled = ui.isConnected && !ui.isBusy) { Text("▶ Run", maxLines = 1, softWrap = false) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.runShell("pm list packages -3") }, enabled = ui.isConnected && !ui.isBusy) { Text("แพ็กเกจแอปเสริม", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(onClick = { vm.runShell("dumpsys device_policy") }, enabled = ui.isConnected && !ui.isBusy) { Text("เช็ก Device Owner", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(onClick = { vm.runShell("getprop ro.product.model") }, enabled = ui.isConnected && !ui.isBusy) { Text("รุ่นจอรถ", fontSize = 12.sp, maxLines = 1, softWrap = false) }
            OutlinedButton(onClick = { vm.runShell("am start -n com.jaecoo.media/.MainActivity") }, enabled = ui.isConnected && !ui.isBusy) { Text("เปิด JaecooMedia", fontSize = 12.sp, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun StudioInspectorPanel(vm: StudioViewModel, ui: StudioUiState, p: StudioPalette) {
    val listState = rememberLazyListState()
    LaunchedEffect(ui.logs.size) {
        if (ui.logs.isNotEmpty()) {
            listState.animateScrollToItem(ui.logs.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .width(325.dp)
            .fillMaxHeight()
            .background(p.surface.copy(alpha = 0.72f))
            .border(1.dp, p.border)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("INSPECTOR & CONSOLE", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Execution Telemetry", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                        val file = pickSaveTextFile("ส่งออก Execution Telemetry Log", "jaecoo-studio-log-$stamp.txt")
                        if (file != null) vm.exportLogsTo(file)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) { Text("💾 Export", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                OutlinedButton(
                    onClick = vm::clearLogs,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) { Text("ล้าง", fontSize = 11.sp, maxLines = 1, softWrap = false) }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF030712))
                .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(ui.logs) { line ->
                val color = when {
                    line.contains("[ADB]") -> Color(0xFF67E8F9)
                    line.contains("[HTTP]") -> Color(0xFFA78BFA)
                    line.contains("[NET]") -> Color(0xFF34D399)
                    else -> Color(0xFFCBD5E1)
                }
                Text(line, color = color, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        GlassCard(p, Modifier.fillMaxWidth()) {
            Text("ADB BINARY STATUS", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (ui.adbReady) "✓ Ready: ${ui.adbPath}" else "⚠ ไม่พบ adb (วาง adb/adb.exe ใน ~/.jaecoo-studio)",
                color = if (ui.adbReady) MintAccent else RoseAccent,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun GlassCard(
    p: StudioPalette,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .border(1.dp, borderColor ?: p.border, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        content()
    }
}

private fun pickLocalFile(title: String, vararg extensionFilters: String): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    dialog.setFilenameFilter { _, name ->
        val lower = name.lowercase(Locale.ROOT)
        extensionFilters.any { lower.endsWith(it) }
    }
    dialog.isVisible = true
    val dir = dialog.directory ?: return null
    val file = dialog.file ?: return null
    return File(dir, file)
}

private fun pickSaveTextFile(title: String, defaultName: String): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
    dialog.file = defaultName
    dialog.isVisible = true
    val dir = dialog.directory ?: return null
    val file = dialog.file ?: return null
    val finalName = if (file.endsWith(".txt", ignoreCase = true) || file.endsWith(".log", ignoreCase = true)) file else "$file.txt"
    return File(dir, finalName)
}

private fun pickLocalDirectory(title: String): File? {
    System.setProperty("apple.awt.fileDialogForDirectories", "true")
    return try {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.isVisible = true
        val dir = dialog.directory ?: return null
        val file = dialog.file ?: return File(dir)
        File(dir, file)
    } finally {
        System.setProperty("apple.awt.fileDialogForDirectories", "false")
    }
}
