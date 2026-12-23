package com.nebula.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import com.nebula.music.data.model.Song
import com.nebula.music.ui.components.SongRow
import com.nebula.music.ui.fx.FluidBackground
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.player.formatCount
import com.nebula.music.ui.theme.rememberArtColors
import kotlinx.coroutines.launch

@Composable
fun PlaylistDetailScreen(
    app: NebulaApp,
    initial: Playlist,
    bottomPadding: Dp,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    val playerState by app.player.state.collectAsState()
    val likedIds by app.session.liked.collectAsState()

    var playlist by remember(initial.id) { mutableStateOf(initial) }
    var songs by remember(initial.id) { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember(initial.id) { mutableStateOf(true) }

    val colors = rememberArtColors(playlist.coverUrl)

    LaunchedEffect(initial.id) {
        loading = true
        runCatching { app.api.playlistDetail(initial.id) }
            .onSuccess { (pl, list) ->
                playlist = pl
                songs = list
            }
            .onFailure {
                app.events.tryEmit("歌单加载失败：${it.message}")
            }
        loading = false
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize()) {
        // Playlist-specific dynamic fluid shader backdrop
        FluidBackground(
            colors = colors.gradient,
            speed = 0.65f,
            reactive = true,
            dim = 0.42f,
            modifier = Modifier.fillMaxSize(),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusTop + 10.dp,
                bottom = bottomPadding + 32.dp,
            ),
        ) {
            // Top Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .glass(CircleShape, alpha = 0.14f)
                            .bounceClick(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "歌单声景",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Hero Artwork + Metadata Card
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = playlist.coverUrl?.let { "$it?param=500y500" },
                        contentDescription = playlist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(132.dp)
                            .shadow(22.dp, RoundedCornerShape(24.dp), spotColor = colors.accent)
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.deep),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!playlist.creatorName.isNullOrBlank()) {
                            Text(
                                text = "by ${playlist.creatorName}",
                                color = colors.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        if (!playlist.description.isNullOrBlank()) {
                            Text(
                                text = playlist.description!!,
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        val meta = buildString {
                            if (songs.isNotEmpty()) append("${songs.size} 首曲目")
                            else if (playlist.trackCount > 0) append("${playlist.trackCount} 首曲目")
                            if (playlist.playCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${formatCount(playlist.playCount)} 播放")
                            }
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                color = Color.White.copy(alpha = 0.48f),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }

            // Play All / Shuffle Action Bar
            if (songs.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(colors.accent, colors.primary)))
                                .bounceClick(scaleDown = 0.96f) { app.player.playList(songs, 0) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("播放全部 (${songs.size})", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }

                        Row(
                            modifier = Modifier
                                .height(46.dp)
                                .clip(RoundedCornerShape(50))
                                .glass(RoundedCornerShape(50), alpha = 0.14f, rim = 0.28f)
                                .bounceClick(scaleDown = 0.96f) {
                                    app.player.playList(songs.shuffled(), 0)
                                }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("随机漫游", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 56.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
            } else {
                itemsIndexed(songs, key = { i, s -> "${s.id}_$i" }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        isPlayingThis = playerState.song?.id == song.id,
                        isLiked = song.id in likedIds,
                        accent = colors.accent,
                        onClick = { app.player.playList(songs, index) },
                        onPlayNext = {
                            app.player.playNext(song)
                            app.events.tryEmit("已加入下一首播放")
                        },
                        onToggleLike = {
                            if (!app.session.isLoggedIn) {
                                app.events.tryEmit("登录网易云账号后可同步喜欢")
                            } else {
                                scope.launch { app.session.toggleLike(song.id) }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}
