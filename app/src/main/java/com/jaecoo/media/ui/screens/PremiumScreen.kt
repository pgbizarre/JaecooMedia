package com.jaecoo.media.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaecoo.media.R
import com.jaecoo.media.premium.PremiumUiState
import com.jaecoo.media.ui.theme.AccentBlue
import com.jaecoo.media.ui.theme.AccentCyan
import com.jaecoo.media.ui.theme.BgDark
import com.jaecoo.media.ui.theme.BorderSubtle
import com.jaecoo.media.ui.theme.FavoriteGold
import com.jaecoo.media.ui.theme.SurfaceDark
import com.jaecoo.media.ui.theme.SurfaceElevated
import com.jaecoo.media.ui.theme.TextPrimary
import com.jaecoo.media.ui.theme.TextSecondary

@Composable
fun PremiumScreen(
    uiState: PremiumUiState,
    onLogin: (email: String, password: String) -> Unit,
    onVerifySession: () -> Unit,
    onRequestPasswordReset: (email: String) -> Unit,
    onConfirmPasswordReset: (email: String, code: String, newPassword: String) -> Unit,
    onDownloadGmaps: () -> Unit,
    onOpenGmaps: () -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onLogout: () -> Unit,
    onRefreshInstalled: () -> Unit,
    onClearBanner: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRefreshInstalled()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        val isWide = maxWidth >= 780.dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Status / Error Banner
            if (!uiState.statusMessage.isNullOrBlank() || !uiState.errorMessage.isNullOrBlank()) {
                val isErr = !uiState.errorMessage.isNullOrBlank()
                val msg = uiState.errorMessage ?: uiState.statusMessage.orEmpty()
                val bg = if (isErr) Color(0xFF451A22) else Color(0xFF0D2E2A)
                val border = if (isErr) Color(0xFFF43F5E) else Color(0xFF10B981)
                val fg = if (isErr) Color(0xFFFDA4AF) else Color(0xFF6EE7B7)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, color = fg, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearBanner) {
                        Text("ปิด", color = fg, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AdminLineContactCard(modifier = Modifier.weight(0.95f))
                    PremiumAccountCard(
                        uiState = uiState,
                        onLogin = onLogin,
                        onVerifySession = onVerifySession,
                        onRequestPasswordReset = onRequestPasswordReset,
                        onConfirmPasswordReset = onConfirmPasswordReset,
                        onDownloadGmaps = onDownloadGmaps,
                        onOpenGmaps = onOpenGmaps,
                        onUpdateServerUrl = onUpdateServerUrl,
                        onLogout = onLogout,
                        modifier = Modifier.weight(1.35f)
                    )
                }
            } else {
                PremiumAccountCard(
                    uiState = uiState,
                    onLogin = onLogin,
                    onVerifySession = onVerifySession,
                    onRequestPasswordReset = onRequestPasswordReset,
                    onConfirmPasswordReset = onConfirmPasswordReset,
                    onDownloadGmaps = onDownloadGmaps,
                    onOpenGmaps = onOpenGmaps,
                    onUpdateServerUrl = onUpdateServerUrl,
                    onLogout = onLogout,
                    modifier = Modifier.fillMaxWidth()
                )
                AdminLineContactCard(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AdminLineContactCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, FavoriteGold.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
        color = SurfaceDark
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = FavoriteGold,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "ติดต่อ Admin เพื่อสมัคร / ขอรับรหัส",
                    color = FavoriteGold,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
            }

            Text(
                text = "สแกน QR LINE ด้านล่างเพื่อติดต่อ Admin รับรายละเอียดโอน PromptPay และรับบัญชี Email + รหัสผ่านสำหรับปลดล็อกโหลดแอป JaecooGMaps",
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.qr_line_pgstorepg),
                    contentDescription = "LINE Admin pgstorepg QR",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(210.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0E2920))
                    .border(1.dp, Color(0xFF10B981).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "หรือชื่อ Line id: pgstorepg",
                    color = Color(0xFF34D399),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceElevated)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("เงื่อนไขการใช้งาน Premium:", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("• จำกัด 1 บัญชี ต่อ 1 เครื่องรถ (Jaecoo J5) เพื่อป้องกันการนำไปใช้ซ้ำ", color = TextSecondary, fontSize = 12.sp)
                Text("• แอป JaecooGMaps รวม Google Maps GPS, YouTube Music (ไม่มีโฆษณา), Floating Popup และเว็บเบราว์เซอร์", color = TextSecondary, fontSize = 12.sp)
                Text("• หากเปลี่ยนจอรถสามารถแจ้ง Line id: pgstorepg เพื่อปลดล็อกเครื่องได้", color = TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PremiumAccountCard(
    uiState: PremiumUiState,
    onLogin: (email: String, password: String) -> Unit,
    onVerifySession: () -> Unit,
    onRequestPasswordReset: (email: String) -> Unit,
    onConfirmPasswordReset: (email: String, code: String, newPassword: String) -> Unit,
    onDownloadGmaps: () -> Unit,
    onOpenGmaps: () -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var emailInput by remember(uiState.email) { mutableStateOf(uiState.email) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    var showForgotMode by remember { mutableStateOf(false) }
    var otpInput by remember { mutableStateOf("") }
    var newPwInput by remember { mutableStateOf("") }

    var showServerEditor by remember { mutableStateOf(false) }
    var serverUrlDraft by remember(uiState.serverUrl) { mutableStateOf(uiState.serverUrl) }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
        color = SurfaceDark
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (uiState.isLoggedIn) "บัญชี Premium ของคุณ" else "เข้าสู่ระบบสมาชิก Premium",
                    color = AccentCyan,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                IconButton(onClick = { showServerEditor = !showServerEditor }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "ตั้งค่าเซิร์ฟเวอร์",
                        tint = TextSecondary
                    )
                }
            }

            if (showServerEditor) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("URL ระบบหลังบ้าน Cloudflare Pages:", color = TextSecondary, fontSize = 12.sp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = serverUrlDraft,
                            onValueChange = { serverUrlDraft = it },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = premiumInputColors()
                        )
                        Button(
                            onClick = {
                                onUpdateServerUrl(serverUrlDraft)
                                showServerEditor = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDark)
                        ) {
                            Text("บันทึก", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Device ID Info Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("รหัสเครื่องรถ (1 Device Lock):", color = TextSecondary, fontSize = 12.sp)
                Text(uiState.deviceId, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }

            if (uiState.isLoggedIn) {
                // Logged-In Member Panel + Download JaecooGMaps
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0E2538))
                        .border(1.dp, AccentCyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF34D399))
                        Text(
                            text = "ยืนยันสิทธิ์สำเร็จ: ${uiState.displayName}",
                            color = Color(0xFF34D399),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                    Text("อีเมล: ${uiState.email}", color = TextPrimary, fontSize = 13.5.sp)
                    Text(
                        text = "สถานะสิทธิ์: ${if (uiState.expiresAt.isNullOrBlank()) "ใช้งานได้ตลอดชีพ" else "ใช้งานได้ถึง ${uiState.expiresAt}"}",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    if (uiState.isGmapsInstalled) {
                        Text(
                            text = "ติดตั้งบนรถแล้ว: JaecooGMaps v${uiState.installedGmapsVersion ?: "-"}",
                            color = FavoriteGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                // Download Progress
                if (uiState.isDownloadingGmaps) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { (uiState.downloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = FavoriteGold,
                            trackColor = SurfaceElevated
                        )
                        Text(
                            text = "กำลังดาวน์โหลด JaecooGMaps... ${uiState.downloadProgress}%",
                            color = FavoriteGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                val verLabel = if (uiState.gmapsVersionName.isNotBlank()) " v${uiState.gmapsVersionName}" else ""
                Button(
                    onClick = onDownloadGmaps,
                    enabled = !uiState.isDownloadingGmaps && !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FavoriteGold,
                        contentColor = Color(0xFF1F1400)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (uiState.isGmapsInstalled) {
                            "ดาวน์โหลด & อัปเดต JaecooGMaps$verLabel"
                        } else {
                            "ดาวน์โหลด & ติดตั้ง JaecooGMaps$verLabel"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }

                if (uiState.isGmapsInstalled) {
                    Button(
                        onClick = onOpenGmaps,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF10B981),
                            contentColor = Color(0xFF032016)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("เปิดใช้งาน JaecooGMaps ทันที", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onVerifySession,
                        enabled = !uiState.isLoading,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp), tint = AccentCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("เช็กสิทธิ์ล่าสุด", color = AccentCyan, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onLogout,
                        enabled = !uiState.isDownloadingGmaps,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFFFDA4AF))
                        Spacer(Modifier.width(6.dp))
                        Text("ออกจากระบบ", color = Color(0xFFFDA4AF), fontWeight = FontWeight.Bold)
                    }
                }
            } else if (!showForgotMode) {
                // Login Form
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("อีเมลที่สมัคร Premium") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    colors = premiumInputColors()
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it },
                    label = { Text("รหัสผ่าน") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "แสดงรหัสผ่าน",
                                tint = TextSecondary
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = premiumInputColors()
                )

                Button(
                    onClick = { onLogin(emailInput, passwordInput) },
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = BgDark),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = BgDark, strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("เข้าสู่ระบบ Premium & ผูกเครื่องนี้", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showForgotMode = true }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LockReset, contentDescription = null, tint = FavoriteGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ลืมรหัสผ่าน / รีเซ็ตรหัสผ่านด้วย OTP", color = FavoriteGold, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            } else {
                // Self-Service Forgot / Reset Password Form
                Text(
                    text = "รีเซ็ตรหัสผ่านด้วยตนเอง (OTP)",
                    color = FavoriteGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("อีเมลบัญชี Premium") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    colors = premiumInputColors()
                )

                Button(
                    onClick = { onRequestPasswordReset(emailInput) },
                    enabled = !uiState.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("1. ขอรหัส OTP 6 หลักไปยังอีเมล", fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { otpInput = it },
                    label = { Text("รหัส OTP 6 หลัก (จากอีเมล หรือ Admin)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    colors = premiumInputColors()
                )

                OutlinedTextField(
                    value = newPwInput,
                    onValueChange = { newPwInput = it },
                    label = { Text("รหัสผ่านใหม่ (อย่างน้อย 6 ตัวอักษร)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    colors = premiumInputColors()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showForgotMode = false },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("กลับไป Login", color = TextSecondary)
                    }
                    Button(
                        onClick = { onConfirmPasswordReset(emailInput, otpInput, newPwInput) },
                        enabled = !uiState.isLoading,
                        modifier = Modifier.weight(1.4f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF032016))
                    ) {
                        Text("2. ยืนยันตั้งรหัสใหม่", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun premiumInputColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = SurfaceElevated,
    unfocusedContainerColor = SurfaceElevated,
    focusedBorderColor = AccentCyan,
    unfocusedBorderColor = BorderSubtle,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = AccentCyan,
    unfocusedLabelColor = TextSecondary
)
