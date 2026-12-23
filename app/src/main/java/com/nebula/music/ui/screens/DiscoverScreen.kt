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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.Playlist
import com.nebula.music.ui.components.PlaylistCard
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.fx.shimmer
import com.nebula.music.ui.player.formatCount
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.absoluteValue

@Composable
fun DiscoverScreen(
    app: NebulaApp,
    accent: Color,
    bottomPadding: Dp,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenLogin: () -> Unit,
    onExpandPlayer: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val profile by app.session.profile.collectAsState()
    val sessionVersion by app.session.version.collectAsState()

    var recommended by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var toplists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var busyHero by remember { mutableStateOf(false) }

    LaunchedEffect(sessionVersion, reloadTick) {
        loading = recommended.isEmpty()
        val recJob = async { runCatching { app.api.recommendPlaylists() }.getOrDefault(emptyList()) }
        val topJob = async { runCatching { app.api.toplists() }.getOrDefault(emptyList()) }
        val r = recJob.await()
        val t = topJob.await()
        if (r.isNotEmpty()) recommended = r
        if (t.isNotEmpty()) toplists = t
        loading = false
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = statusTop + 12.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // 1. Futuristic Brand Header + Account Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = greetingText(),
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = "星云 NEBULA",
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { reloadTick++ }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = Color.White.copy(alpha = 0.7f))
                    }
                    val user = profile
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .glass(RoundedCornerShape(50), alpha = 0.14f, rim = 0.3f)
                            .clickable { if (user == null) onOpenLogin() else app.events.tryEmit("当前已登录：${user.nickname}") }
                            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (user?.avatarUrl != null) {
                            AsyncImage(
                                model = "${user.avatarUrl}?param=100y100",
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(28.dp).clip(CircleShape),
                            )
                        } else {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(accent.copy(alpha = 0.3f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = user?.nickname ?: "连接网易云",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 2. Bento Hero Quick-Launch Cards (Daily Recommend / Hot Blast + Personal FM)
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Card A: Daily Recommend (logged in) or Hot Chart Instant Play (guest)
                BentoActionCard(
                    title = if (profile != null) "每日推荐" else "热歌风暴",
                    subtitle = if (profile != null) "专属口味智能精选" else "一键畅听云音乐热歌",
                    gradient = listOf(accent.copy(alpha = 0.85f), Color(0xFF5B1BB5)),
                    icon = Icons.Rounded.AutoAwesome,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (busyHero) return@BentoActionCard
                        scope.launch {
                            busyHero = true
                            val songs = runCatching {
                                if (profile != null) {
                                    app.api.dailySongs()
                                } else {
                                    app.api.playlistDetail(3778678L).second.filter { !it.isVip }.ifEmpty {
                                        app.api.playlistDetail(3778678L).second
                                    }
                                }
                            }.getOrDefault(emptyList())
                            busyHero = false
                            if (songs.isNotEmpty()) {
                                app.player.playList(songs, 0)
                                onExpandPlayer()
                            } else {
                                app.events.tryEmit("获取曲目失败，请稍后重试")
                            }
                        }
                    },
                )

                // Card B: Personal Roaming FM
                BentoActionCard(
                    title = "私人漫游 FM",
                    subtitle = if (profile != null) "偶遇未知的心动旋律" else "随机声波星际漫游",
                    gradient = listOf(Color(0xFF1E3C72), Color(0xFF2A5298), accent.copy(alpha = 0.65f)),
                    icon = Icons.Rounded.Radio,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (busyHero) return@BentoActionCard
                        scope.launch {
                            busyHero = true
                            val songs = runCatching {
                                val fm = if (profile != null) app.api.personalFm() else emptyList()
                                fm.ifEmpty {
                                    val pool = app.api.playlistDetail(3778678L).second
                                    pool.filter { !it.isVip }.shuffled().take(25).ifEmpty { pool.shuffled().take(25) }
                                }
                            }.getOrDefault(emptyList())
                            busyHero = false
                            if (songs.isNotEmpty()) {
                                app.player.playList(songs, 0)
                                onExpandPlayer()
                            } else {
                                app.events.tryEmit("漫游电台连接失败")
                            }
                        }
                    },
                )
            }
        }

        // 3. 3D Parallax Featured Playlists Carousel
        if (loading) {
            item {
                Box(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .height(195.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .shimmer(),
                )
            }
        } else if (recommended.isNotEmpty()) {
            val heroList = recommended.take(6)
            item {
                Column {
                    SectionTitle("星云焦点 · 3D 甄选", "左右滑动体验景深视差")
                    val pagerState = rememberPagerState(initialPage = 0, pageCount = { heroList.size })
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 32.dp),
                        pageSpacing = 14.dp,
                        modifier = Modifier.fillMaxWidth().height(196.dp),
                    ) { page ->
                        val pl = heroList[page]
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        val absOff = pageOffset.absoluteValue.coerceIn(0f, 1f)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val s = lerp(1f, 0.88f, absOff)
                                    scaleX = s; scaleY = s
                                    rotationY = pageOffset * -16f
                                    cameraDistance = 14f * density
                                    alpha = lerp(1f, 0.65f, absOff)
                                }
                                .clip(RoundedCornerShape(26.dp))
                                .glass(RoundedCornerShape(26.dp), alpha = 0.12f, rim = 0.3f)
                                .clickable { onOpenPlaylist(pl) },
                        ) {
                            AsyncImage(
                                model = pl.coverUrl?.let { "$it?param=600y600" },
                                contentDescription = pl.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                                        ),
                                    ),
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    if (pl.playCount > 0) {
                                        Text(
                                            text = "✦ ${formatCount(pl.playCount)} 次聆听",
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Text(
                                        text = pl.name,
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(26.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Recommended Playlists Horizontal Strip
        if (recommended.size > 6) {
            item {
                Column {
                    SectionTitle("为你推荐的声景", "网易云实时热门歌单")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(recommended.drop(6), key = { it.id }) { pl ->
                            PlaylistCard(
                                playlist = pl,
                                accent = accent,
                                onClick = { onOpenPlaylist(pl) },
                                modifier = Modifier.width(142.dp),
                            )
                        }
                    }
                }
            }
        }

        // 5. Cloud Music Official Toplists Matrix
        if (toplists.isNotEmpty()) {
            item {
                SectionTitle("云音乐巅峰榜单", "全网热度风向标")
            }
            val rows = toplists.take(12).chunked(2)
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    pair.forEach { board ->
                        ToplistGlassTile(
                            playlist = board,
                            accent = accent,
                            onClick = { onOpenPlaylist(board) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BentoActionCard(
    title: String,
    subtitle: String,
    gradient: List<Color>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .height(108.dp)
            .clip(shape)
            .background(Brush.linearGradient(gradient, start = Offset.Zero, end = Offset(400f, 300f)))
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
            .bounceClick(scaleDown = 0.95f, onClick = onClick)
            .padding(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.22f),
            modifier = Modifier.align(Alignment.TopEnd).size(44.dp),
        )
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ToplistGlassTile(
    playlist: Playlist,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .glass(shape, alpha = 0.08f, rim = 0.20f)
            .bounceClick(scaleDown = 0.96f, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = playlist.coverUrl?.let { "$it?param=240y240" },
            contentDescription = playlist.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(58.dp).clip(RoundedCornerShape(13.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = playlist.description?.takeIf { it.isNotBlank() } ?: "每日更新",
                color = accent.copy(alpha = 0.85f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, color = Color.White.copy(alpha = 0.50f), fontSize = 12.sp)
    }
}

private fun greetingText(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (h) {
        in 5..11 -> "MORNING AURORA · 早安声波"
        in 12..17 -> "AFTERNOON PULSE · 午后律动"
        in 18..22 -> "NIGHT NEBULA · 夜幕星云"
        else -> "MIDNIGHT DRIFT · 深夜漫游"
    }
}
