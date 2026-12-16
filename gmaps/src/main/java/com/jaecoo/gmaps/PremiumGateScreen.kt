package com.jaecoo.gmaps

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PremiumLicenseGateScreen(
    ui: LicenseUiState,
    onLogin: (email: String, password: String) -> Unit,
    onRequestReset: (email: String) -> Unit,
    onConfirmReset: (email: String, code: String, newPassword: String) -> Unit,
    onUpdateServerUrl: (String) -> Unit
) {
    val bgDark = Color(0xFF0B1120)
    val cardBg = Color(0xFF111827)
    val elevated = Color(0xFF1E293B)
    val cyan = Color(0xFF22D3EE)
    val gold = Color(0xFFFBBF24)
    val mint = Color(0xFF10B981)

    var emailInput by remember(ui.email) { mutableStateOf(ui.email) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var forgotMode by remember { mutableStateOf(false) }
    var otpInput by remember { mutableStateOf("") }
    var newPwInput by remember { mutableStateOf("") }
    var showServerEdit by remember { mutableStateOf(false) }
    var serverDraft by remember(ui.serverUrl) { mutableStateOf(ui.serverUrl) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgDark)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        val isWide = maxWidth >= 760.dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!ui.errorMessage.isNullOrBlank() || !ui.statusMessage.isNullOrBlank()) {
                val isErr = !ui.errorMessage.isNullOrBlank()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isErr) Color(0xFF451A22) else Color(0xFF0E2920))
                        .border(
                            1.dp,
                            if (isErr) Color(0xFFF43F5E) else mint,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        text = ui.errorMessage ?: ui.statusMessage.orEmpty(),
                        color = if (isErr) Color(0xFFFDA4AF) else Color(0xFF6EE7B7),
                        fontSize = 13.5.sp
                    )
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    GateFormCard(
                        modifier = Modifier.weight(1.3f),
                        ui = ui,
                        cardBg = cardBg,
                        elevated = elevated,
                        cyan = cyan,
                        gold = gold,
                        mint = mint,
                        emailInput = emailInput,
                        onEmailChange = { emailInput = it },
                        passwordInput = passwordInput,
                        onPasswordChange = { passwordInput = it },
                        showPassword = showPassword,
                        onTogglePassword = { showPassword = !showPassword },
                        forgotMode = forgotMode,
                        onToggleForgot = { forgotMode = it },
                        otpInput = otpInput,
                        onOtpChange = { otpInput = it },
                        newPwInput = newPwInput,
                        onNewPwChange = { newPwInput = it },
                        showServerEdit = showServerEdit,
                        onToggleServerEdit = { showServerEdit = !showServerEdit },
                        serverDraft = serverDraft,
                        onServerDraftChange = { serverDraft = it },
                        onSaveServer = {
                            onUpdateServerUrl(serverDraft)
                            showServerEdit = false
                        },
                        onLogin = { onLogin(emailInput, passwordInput) },
                        onRequestReset = { onRequestReset(emailInput) },
                        onConfirmReset = { onConfirmReset(emailInput, otpInput, newPwInput) }
                    )

                    GateContactCard(
                        modifier = Modifier.weight(0.9f),
                        cardBg = cardBg,
                        gold = gold
                    )
                }
            } else {
                GateFormCard(
                    modifier = Modifier.fillMaxWidth(),
                    ui = ui,
                    cardBg = cardBg,
                    elevated = elevated,
                    cyan = cyan,
                    gold = gold,
                    mint = mint,
                    emailInput = emailInput,
                    onEmailChange = { emailInput = it },
                    passwordInput = passwordInput,
                    onPasswordChange = { passwordInput = it },
                    showPassword = showPassword,
                    onTogglePassword = { showPassword = !showPassword },
                    forgotMode = forgotMode,
                    onToggleForgot = { forgotMode = it },
                    otpInput = otpInput,
                    onOtpChange = { otpInput = it },
                    newPwInput = newPwInput,
                    onNewPwChange = { newPwInput = it },
                    showServerEdit = showServerEdit,
                    onToggleServerEdit = { showServerEdit = !showServerEdit },
                    serverDraft = serverDraft,
                    onServerDraftChange = { serverDraft = it },
                    onSaveServer = {
                        onUpdateServerUrl(serverDraft)
                        showServerEdit = false
                    },
                    onLogin = { onLogin(emailInput, passwordInput) },
                    onRequestReset = { onRequestReset(emailInput) },
                    onConfirmReset = { onConfirmReset(emailInput, otpInput, newPwInput) }
                )

                GateContactCard(
                    modifier = Modifier.fillMaxWidth(),
                    cardBg = cardBg,
                    gold = gold
                )
            }
        }
    }
}

@Composable
private fun GateFormCard(
    modifier: Modifier,
    ui: LicenseUiState,
    cardBg: Color,
    elevated: Color,
    cyan: Color,
    gold: Color,
    mint: Color,
    emailInput: String,
    onEmailChange: (String) -> Unit,
    passwordInput: String,
    onPasswordChange: (String) -> Unit,
    showPassword: Boolean,
    onTogglePassword: () -> Unit,
    forgotMode: Boolean,
    onToggleForgot: (Boolean) -> Unit,
    otpInput: String,
    onOtpChange: (String) -> Unit,
    newPwInput: String,
    onNewPwChange: (String) -> Unit,
    showServerEdit: Boolean,
    onToggleServerEdit: () -> Unit,
    serverDraft: String,
    onServerDraftChange: (String) -> Unit,
    onSaveServer: () -> Unit,
    onLogin: () -> Unit,
    onRequestReset: () -> Unit,
    onConfirmReset: () -> Unit
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = elevated,
        unfocusedContainerColor = elevated,
        focusedBorderColor = cyan,
        unfocusedBorderColor = Color(0xFF334155),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color(0xFFE2E8F0)
    )

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, cyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
        color = cardBg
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = gold)
                    Text(
                        text = "ยืนยันสิทธิ์ JaecooGMaps Premium",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp
                    )
                }
                IconButton(onClick = onToggleServerEdit) {
                    Icon(Icons.Default.Settings, contentDescription = "Server", tint = Color(0xFF94A3B8))
                }
            }

            Text(
                text = "จำกัด 1 บัญชี ต่อ 1 เครื่องรถ • สามารถเข้าสู่ระบบผ่านแอป JaecooMedia แท็บ Premium แล้วกดเปิดแอปนี้ได้เช่นกัน",
                color = Color(0xFF94A3B8),
                fontSize = 12.5.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(elevated)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Device ID:", color = Color(0xFF94A3B8), fontSize = 12.sp)
                Text(ui.deviceId, color = cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            if (showServerEdit) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = serverDraft,
                        onValueChange = onServerDraftChange,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = fieldColors
                    )
                    Button(
                        onClick = onSaveServer,
                        colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                    ) {
                        Text("บันทึก", fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!forgotMode) {
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = onEmailChange,
                    label = { Text("อีเมล Premium") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = onPasswordChange,
                    label = { Text("รหัสผ่าน") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = onTogglePassword) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                Button(
                    onClick = onLogin,
                    enabled = !ui.isChecking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF1F1400)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (ui.isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF1F1400), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("ปลดล็อกเข้าใช้งาน JaecooGMaps", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleForgot(true) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LockReset, contentDescription = null, tint = cyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ลืมรหัสผ่าน / รีเซ็ต OTP", color = cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            } else {
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = onEmailChange,
                    label = { Text("อีเมล Premium") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                Button(
                    onClick = onRequestReset,
                    enabled = !ui.isChecking,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF06121E))
                ) {
                    Text("1. ขอรหัส OTP รีเซ็ตรหัสผ่าน", fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = otpInput,
                    onValueChange = onOtpChange,
                    label = { Text("รหัส OTP 6 หลัก") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                OutlinedTextField(
                    value = newPwInput,
                    onValueChange = onNewPwChange,
                    label = { Text("รหัสผ่านใหม่ (อย่างน้อย 6 ตัว)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = fieldColors
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onToggleForgot(false) }, modifier = Modifier.weight(1f)) {
                        Text("กลับไป Login", color = Color(0xFF94A3B8))
                    }
                    Button(
                        onClick = onConfirmReset,
                        enabled = !ui.isChecking,
                        modifier = Modifier.weight(1.3f),
                        colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = Color(0xFF032016))
                    ) {
                        Text("2. ยืนยันตั้งรหัสใหม่", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun GateContactCard(
    modifier: Modifier,
    cardBg: Color,
    gold: Color
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, gold.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
        color = cardBg
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ยังไม่มีบัญชีหรือต้องการปลดล็อกเครื่อง?",
                color = gold,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .padding(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.qr_line_pgstorepg),
                    contentDescription = "LINE pgstorepg",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(170.dp)
                )
            }
            Text(
                text = "หรือชื่อ Line id: pgstorepg",
                color = Color(0xFF34D399),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            Text(
                text = "ติดต่อ Admin เพื่อรับรหัสผ่าน PromptPay หรือแจ้งย้ายเครื่อง",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
