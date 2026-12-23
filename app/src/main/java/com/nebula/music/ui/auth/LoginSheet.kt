package com.nebula.music.ui.auth

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.nebula.music.NebulaApp
import com.nebula.music.data.netease.QrState
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LoginSheet(
    app: NebulaApp,
    accent: Color,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) } // 0: QR, 1: SMS, 2: Password
    val tabs = listOf("扫码登录 (推荐)", "短信验证码", "账号密码")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF2100D1C),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("连接网易云音乐", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(
                "APP 内直连加密协议 · 同步你的红心、日推与私藏歌单",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.58f),
                modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
            )

            // Segmented Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .glass(RoundedCornerShape(50), alpha = 0.08f)
                    .padding(4.dp),
            ) {
                tabs.forEachIndexed { idx, title ->
                    val selected = tab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accent.copy(alpha = 0.28f) else Color.Transparent)
                            .clickable { tab = idx }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.58f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            AnimatedContent(targetState = tab, label = "login_tab") { currentTab ->
                when (currentTab) {
                    0 -> QrLoginTab(
                        app = app,
                        accent = accent,
                        onSuccess = {
                            app.session.refresh()
                            app.events.tryEmit("欢迎回来，网易云账号已连接！")
                            onDismiss()
                        },
                    )
                    1 -> SmsLoginTab(
                        app = app,
                        accent = accent,
                        onSwitchToQr = { tab = 0 },
                        onSuccess = {
                            app.session.refresh()
                            app.events.tryEmit("登录成功！")
                            onDismiss()
                        },
                    )
                    2 -> PasswordLoginTab(
                        app = app,
                        accent = accent,
                        onSwitchToQr = { tab = 0 },
                        onSuccess = {
                            app.session.refresh()
                            app.events.tryEmit("登录成功！")
                            onDismiss()
                        },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "暂不登录 · 以游客模式继续畅听",
                color = Color.White.copy(alpha = 0.52f),
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun QrLoginTab(
    app: NebulaApp,
    accent: Color,
    onSuccess: () -> Unit,
) {
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var state by remember { mutableStateOf<QrState>(QrState.Waiting) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loadingKey by remember { mutableStateOf(true) }

    LaunchedEffect(reloadNonce) {
        loadingKey = true
        qrBitmap = null
        state = QrState.Waiting
        val keyResult = runCatching { app.api.qrKey() }
        val key = keyResult.getOrNull()
        if (key == null) {
            loadingKey = false
            state = QrState.Error(keyResult.exceptionOrNull()?.message ?: "获取二维码失败")
            return@LaunchedEffect
        }
        val url = app.api.qrUrl(key)
        qrBitmap = withContext(Dispatchers.Default) { generateQrBitmap(url, 560) }
        loadingKey = false

        while (isActive) {
            delay(2000)
            val next = runCatching { app.api.qrCheck(key) }.getOrNull() ?: continue
            state = next
            when (next) {
                is QrState.Success -> {
                    onSuccess()
                    break
                }
                is QrState.Expired, is QrState.Error -> break
                else -> Unit
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color.White, Color(0xFFF3EEFF)),
                    ),
                )
                .border(
                    2.5.dp,
                    Brush.linearGradient(listOf(accent, Color(0xFF7B2FF7), accent)),
                    RoundedCornerShape(28.dp),
                )
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (loadingKey) {
                CircularProgressIndicator(color = accent)
            } else {
                qrBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "网易云登录二维码",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            when (val s = state) {
                is QrState.Scanned -> {
                    Column(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xE6120E20))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!s.avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = s.avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(CircleShape).border(2.dp, accent, CircleShape),
                            )
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(44.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(s.nickname ?: "扫码成功", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("请在手机上点击确认登录", color = accent, fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
                is QrState.Expired, is QrState.Error -> {
                    Column(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xE6120E20))
                            .clickable { reloadNonce++ }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = accent, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (s is QrState.Error) s.message else "二维码已过期",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text("轻触重新生成", color = accent, fontSize = 12.sp)
                    }
                }
                else -> Unit
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "打开手机「网易云音乐 APP」→ 侧边栏扫一扫",
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Text(
            "同设备可截图保存二维码，再打开网易云扫一扫从相册选取",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SmsLoginTab(
    app: NebulaApp,
    accent: Color,
    onSwitchToQr: () -> Unit,
    onSuccess: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var countryCode by remember { mutableStateOf("86") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown--
        }
    }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        cursorColor = accent,
        focusedLabelColor = accent,
        unfocusedLabelColor = Color.White.copy(alpha = 0.55f),
    )

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = countryCode,
                onValueChange = { countryCode = it.filter(Char::isDigit).take(4) },
                label = { Text("区号") },
                prefix = { Text("+", color = Color.White.copy(alpha = 0.7f)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = tfColors,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.width(92.dp),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(15); errorMsg = null },
                label = { Text("手机号码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                colors = tfColors,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter(Char::isDigit).take(8); errorMsg = null },
                label = { Text("短信验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = tfColors,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            )
            val canSend = phone.length >= 6 && countdown == 0 && !busy
            Box(
                modifier = Modifier
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .glass(RoundedCornerShape(16.dp), alpha = if (canSend) 0.18f else 0.06f)
                    .clickable(enabled = canSend) {
                        scope.launch {
                            errorMsg = null
                            runCatching { app.api.sendCaptcha(phone.trim(), countryCode.ifBlank { "86" }) }
                                .onSuccess {
                                    countdown = 60
                                    app.events.tryEmit("验证码已发送")
                                }
                                .onFailure { errorMsg = it.message ?: "发送失败" }
                        }
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (countdown > 0) "${countdown}s" else "获取验证码",
                    color = if (canSend) accent else Color.White.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (errorMsg != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "$errorMsg（如遇风控建议点击切换扫码登录）",
                color = Color(0xFFFF6B8B),
                fontSize = 12.sp,
                modifier = Modifier.clickable { onSwitchToQr() },
            )
        }

        Spacer(Modifier.height(18.dp))

        PrimaryGlowButton(
            text = if (busy) "验证登录中…" else "立即登录",
            accent = accent,
            enabled = phone.length >= 6 && code.length >= 4 && !busy,
            onClick = {
                scope.launch {
                    busy = true
                    errorMsg = null
                    runCatching {
                        app.api.loginCellphone(
                            phone = phone.trim(),
                            captcha = code.trim(),
                            countryCode = countryCode.ifBlank { "86" },
                        )
                    }.onSuccess {
                        busy = false
                        onSuccess()
                    }.onFailure {
                        busy = false
                        errorMsg = it.message ?: "验证码登录失败"
                    }
                }
            },
        )
    }
}

@Composable
private fun PasswordLoginTab(
    app: NebulaApp,
    accent: Color,
    onSwitchToQr: () -> Unit,
    onSuccess: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        cursorColor = accent,
        focusedLabelColor = accent,
        unfocusedLabelColor = Color.White.copy(alpha = 0.55f),
    )

    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = account,
            onValueChange = { account = it; errorMsg = null },
            label = { Text("手机号 或 163网易邮箱") },
            singleLine = true,
            colors = tfColors,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; errorMsg = null },
            label = { Text("登录密码") },
            singleLine = true,
            visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPwd = !showPwd }) {
                    Icon(
                        if (showPwd) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                    )
                }
            },
            colors = tfColors,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = "提示：密码将经本地 MD5 摘要后通过 weapi 双重 AES+RSA 加密直传网易云；高频异地环境可能触发 8821 风控，如遇拦截请优先使用扫码登录。",
            color = Color.White.copy(alpha = 0.44f),
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )

        if (errorMsg != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "$errorMsg → 点此一键切换扫码登录",
                color = Color(0xFFFF6B8B),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onSwitchToQr() },
            )
        }

        Spacer(Modifier.height(18.dp))

        PrimaryGlowButton(
            text = if (busy) "正在加密握手…" else "登录网易云",
            accent = accent,
            enabled = account.isNotBlank() && password.isNotBlank() && !busy,
            onClick = {
                scope.launch {
                    busy = true
                    errorMsg = null
                    val acc = account.trim()
                    runCatching {
                        if (acc.contains('@')) {
                            app.api.loginEmail(acc, password)
                        } else {
                            app.api.loginCellphone(phone = acc, password = password)
                        }
                    }.onSuccess {
                        busy = false
                        onSuccess()
                    }.onFailure {
                        busy = false
                        errorMsg = it.message ?: "登录失败"
                    }
                }
            },
        )
    }
}

@Composable
private fun PrimaryGlowButton(
    text: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(accent, Color(0xFF8A3FFC)))
                } else {
                    Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f)))
                },
            )
            .then(if (enabled) Modifier.bounceClick(scaleDown = 0.96f, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.38f),
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

private fun generateQrBitmap(content: String, size: Int): Bitmap {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1,
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    val dark = 0xFF130B28.toInt()
    val light = 0x00000000
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix.get(x, y)) dark else light
        }
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}
