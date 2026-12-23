package com.nebula.music.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.Playlist
import com.nebula.music.data.model.Song
import com.nebula.music.ui.components.PlaylistCard
import com.nebula.music.ui.components.SongRow
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    app: NebulaApp,
    accent: Color,
    bottomPadding: Dp,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val playerState by app.player.state.collectAsState()
    val likedIds by app.session.liked.collectAsState()
    val showHotSearch by app.settings.showHotSearchFlow.collectAsState()
    val searchHistory by app.settings.searchHistoryFlow.collectAsState()

    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) } // 0: Songs, 1: Playlists
    var hotWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(showHotSearch) {
        if (showHotSearch && hotWords.isEmpty()) {
            hotWords = runCatching { app.api.hotSearch() }.getOrDefault(
                listOf("周杰伦", "陈奕迅", "邓紫棋", "林俊杰", "陶喆", "王菲", "颜人中", "五月天", "YOASOBI", "坂本龙一"),
            )
        }
    }

    fun runSearch(kw: String) {
        val trimmed = kw.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        submittedQuery = trimmed
        app.settings.addSearchHistory(trimmed)
        focusManager.clearFocus()
        scope.launch {
            loading = true
            val sJob = async { runCatching { app.api.search(trimmed, limit = 40) }.getOrDefault(emptyList()) }
            val pJob = async { runCatching { app.api.searchPlaylists(trimmed) }.getOrDefault(emptyList()) }
            songs = sJob.await()
            playlists = pJob.await()
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = statusTop + 12.dp),
    ) {
        Text(
            text = "声波检索",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )

        // Glowing Frosted Search Capsule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .glass(RoundedCornerShape(26.dp), alpha = 0.12f, rim = 0.30f)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("搜索网易云歌曲、歌手、专辑、歌单…", color = Color.White.copy(alpha = 0.42f), fontSize = 14.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        if (it.isBlank()) submittedQuery = ""
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { query = ""; submittedQuery = "" },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "清除", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable { runSearch(query) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("搜索", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (submittedQuery.isEmpty()) {
            // Search History + Toggleable Hot Search Cloud
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (searchHistory.isNotEmpty()) {
                    item(key = "history") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("搜索历史", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable { app.settings.clearSearchHistory() }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "清空历史",
                                    tint = Color.White.copy(alpha = 0.68f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(3.dp))
                                Text("清空", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            searchHistory.forEach { word ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
                                        .clickable { runSearch(word) }
                                        .padding(start = 13.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = word,
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 180.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { app.settings.removeSearchHistory(word) }
                                            .padding(4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "删除记录",
                                            tint = Color.White.copy(alpha = 0.50f),
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                    }
                }

                item(key = "hot_search") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Color(0xFFFF5E7E), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("全网实时热搜榜", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (showHotSearch) "开启" else "隐藏",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = showHotSearch,
                                onCheckedChange = { app.settings.showHotSearch = it },
                                modifier = Modifier.scale(0.82f),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF0A0812),
                                    checkedTrackColor = accent,
                                    uncheckedThumbColor = Color.White.copy(alpha = 0.72f),
                                    uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                                    uncheckedBorderColor = Color.White.copy(alpha = 0.24f),
                                ),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showHotSearch,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            hotWords.forEachIndexed { idx, word ->
                                val top3 = idx < 3
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (top3) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.07f))
                                        .border(
                                            1.dp,
                                            if (top3) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                                            RoundedCornerShape(50),
                                        )
                                        .bounceClick(scaleDown = 0.94f) { runSearch(word) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        color = if (top3) accent else Color.White.copy(alpha = 0.45f),
                                        fontWeight = FontWeight.Black,
                                        fontSize = 12.sp,
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = word,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = if (top3) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    if (!showHotSearch) {
                        Text(
                            text = "热搜榜已隐藏，可随时通过上方开关重新显示",
                            color = Color.White.copy(alpha = 0.40f),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }

                    Spacer(Modifier.height(bottomPadding + 24.dp))
                }
            }
        } else {
            // Tabs: Songs | Playlists + Play All action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .glass(RoundedCornerShape(50), alpha = 0.10f)
                        .padding(3.dp),
                ) {
                    listOf("单曲 (${songs.size})", "歌单 (${playlists.size})").forEachIndexed { i, label ->
                        val sel = tab == i
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) accent.copy(alpha = 0.30f) else Color.Transparent)
                                .clickable { tab = i }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else Color.White.copy(alpha = 0.6f))
                        }
                    }
                }

                if (tab == 0 && songs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent)
                            .bounceClick { app.player.playList(songs, 0) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("播放全部", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            } else if (tab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = bottomPadding + 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(songs, key = { i, s -> "${s.id}_$i" }) { index, song ->
                        SongRow(
                            song = song,
                            index = index,
                            isPlayingThis = playerState.song?.id == song.id,
                            isLiked = song.id in likedIds,
                            accent = accent,
                            onClick = { app.player.playList(songs, index) },
                            onPlayNext = {
                                app.player.playNext(song)
                                app.events.tryEmit("已添加至下一首播放")
                            },
                            onToggleLike = {
                                if (!app.session.isLoggedIn) {
                                    app.events.tryEmit("请先登录网易云账号")
                                } else {
                                    scope.launch { app.session.toggleLike(song.id) }
                                }
                            },
                        )
                    }
                }
            } else {
                val rows = playlists.chunked(2)
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = bottomPadding + 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(rows) { _, pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            pair.forEach { pl ->
                                PlaylistCard(
                                    playlist = pl,
                                    accent = accent,
                                    onClick = { onOpenPlaylist(pl) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
