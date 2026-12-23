package com.nebula.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.Playlist
import com.nebula.music.data.model.UserProfile
import com.nebula.music.ui.components.PlaylistCard
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.player.QualityDialog
import com.nebula.music.ui.player.qualityBadge

@Composable
fun LibraryScreen(
    app: NebulaApp,
    accent: Color,
    bottomPadding: Dp,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenLogin: () -> Unit,
) {
    val profile by app.session.profile.collectAsState()
    val version by app.session.version.collectAsState()
    val likedIds by app.session.liked.collectAsState()
    val quality by app.settings.qualityFlow.collectAsState()

    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }

    LaunchedEffect(profile?.userId, version) {
        val uid = profile?.userId
        if (uid == null) {
            playlists = emptyList()
            loading = false
        } else {
            loading = true
            playlists = runCatching { app.api.userPlaylists(uid) }.getOrDefault(emptyList())
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val likedPlaylist = playlists.firstOrNull { it.specialType == 5 } ?: playlists.firstOrNull()
    val otherPlaylists = playlists.filter { it.id != likedPlaylist?.id }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = statusTop + 12.dp,
            bottom = bottomPadding + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text("我的星云库", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }

        // User Profile Banner OR Guest Holographic Card
        item {
            val user = profile
            if (user != null) {
                LoggedInHeroCard(
                    user = user,
                    accent = accent,
                    onLogout = {
                        app.session.logout()
                        app.events.tryEmit("已退出网易云登录，切换为游客模式")
                    },
                )
            } else {
                GuestLoginCard(accent = accent, onOpenLogin = onOpenLogin)
            }
        }

        // Quick Audio & Engine Console Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .glass(RoundedCornerShape(20.dp), alpha = 0.10f, rim = 0.24f)
                        .clickable { showQuality = true }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("串流音质", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        Text(qualityBadge(quality), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .glass(RoundedCornerShape(20.dp), alpha = 0.10f, rim = 0.24f)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF7B2FF7).copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = Color(0xFFC39BFF), modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("实时音频引擎", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        Text("PCM 2048-FFT", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Liked Songs Hero Card (when logged in)
        if (profile != null && likedPlaylist != null) {
            item {
                val shape = RoundedCornerShape(24.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFF3366).copy(alpha = 0.72f), Color(0xFF5A189A).copy(alpha = 0.85f)),
                                start = Offset.Zero,
                                end = Offset(600f, 300f),
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
                        .bounceClick(scaleDown = 0.96f) { onOpenPlaylist(likedPlaylist) }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = likedPlaylist.coverUrl?.let { "$it?param=240y240" },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("我喜欢的音乐", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text(
                            text = "${likedIds.size.coerceAtLeast(likedPlaylist.trackCount)} 首心动旋律 · 实时云端同步",
                            color = Color.White.copy(alpha = 0.80f),
                            fontSize = 12.sp,
                        )
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
        } else if (otherPlaylists.isNotEmpty()) {
            val created = otherPlaylists.filter { it.creatorId == profile?.userId }
            val subscribed = otherPlaylists.filter { it.creatorId != profile?.userId }

            if (created.isNotEmpty()) {
                item {
                    Text("创建的歌单 (${created.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                items(created.chunked(2)) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        pair.forEach { pl ->
                            PlaylistCard(playlist = pl, accent = accent, onClick = { onOpenPlaylist(pl) }, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (subscribed.isNotEmpty()) {
                item {
                    Text("收藏的歌单 (${subscribed.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                items(subscribed.chunked(2)) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        pair.forEach { pl ->
                            PlaylistCard(playlist = pl, accent = accent, onClick = { onOpenPlaylist(pl) }, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showQuality) {
        QualityDialog(
            current = quality,
            accent = accent,
            onSelect = { q ->
                app.settings.quality = q
                app.events.tryEmit("音质已切换至 ${qualityBadge(q)}")
            },
            onDismiss = { showQuality = false },
        )
    }
}

@Composable
private fun LoggedInHeroCard(
    user: UserProfile,
    accent: Color,
    onLogout: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .glass(shape, alpha = 0.14f, rim = 0.30f),
    ) {
        if (!user.backgroundUrl.isNullOrBlank()) {
            AsyncImage(
                model = "${user.backgroundUrl}?param=800y400",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x990D0A18), Color(0xEB0D0A18)),
                        ),
                    ),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = user.avatarUrl?.let { "$it?param=240y240" },
                contentDescription = user.nickname,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .border(2.5.dp, accent, CircleShape),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = user.nickname,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (user.vipType > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(accent)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("黑胶VIP", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
                Text(
                    text = user.signature?.takeIf { it.isNotBlank() } ?: "网易云 UID: ${user.userId}",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .glass(CircleShape, alpha = 0.14f)
                    .clickable(onClick = onLogout),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "退出登录", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GuestLoginCard(
    accent: Color,
    onOpenLogin: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF28124C), Color(0xFF13183A), accent.copy(alpha = 0.35f)),
                    start = Offset.Zero,
                    end = Offset(700f, 500f),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape)
            .padding(22.dp),
    ) {
        Text(
            text = "GUEST MODE · 游客畅听模式",
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "连接你的网易云音乐账号",
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Black,
        )
        Text(
            text = "内置原生 weapi / eapi 加密协议直连网易云，无需任何中转服务器。扫码一键同步你的红心曲库、私人歌单与黑胶 VIP 无损权限。",
            color = Color.White.copy(alpha = 0.68f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(accent, Color(0xFF8A3FFC))))
                .bounceClick(scaleDown = 0.95f, onClick = onOpenLogin)
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("立即登录（支持扫码 / 验证码 / 密码）", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
