package com.nebula.music.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.Lyrics
import com.nebula.music.playback.PlayerUiState
import com.nebula.music.ui.fx.FluidBackground
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.theme.ArtColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Gesture-driven morphing player container:
 *  - expansion = 0f : Floating frosted-glass MiniPlayer hovering above the bottom navigation pill
 *  - expansion = 1f : Edge-to-edge Full-Screen Now Playing stage with AGSL fluid shader,
 *                     3D flippable Vinyl/Hologram stage, Apple-Music staggered spring lyrics,
 *                     real-time FFT visualizers, and waveform scrubber.
 *  - 0f < expansion < 1f : Continuous geometric & shared-cover interpolation driven by finger drag!
 */
@Composable
fun ExpandablePlayerSheet(
    app: NebulaApp,
    playerState: PlayerUiState,
    artColors: ArtColors,
    spectrum: SpectrumState,
    bottomNavClearance: Dp,
    expansion: Animatable<Float, *>,
    onExpansionChanged: (Float) -> Unit,
) {
    val song = playerState.song ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val likedIds by app.session.liked.collectAsState()
    val quality by app.settings.qualityFlow.collectAsState()
    val isLiked = song.id in likedIds

    var lyrics by remember(song.id) { mutableStateOf(Lyrics.EMPTY) }
    var showVinyl by remember { mutableStateOf(true) }
    var vizMode by remember { mutableIntStateOf(app.settings.visualizerStyle) }
    var showQueue by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var livePos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(song.id) {
        lyrics = Lyrics.EMPTY
        runCatching { app.api.lyrics(song.id) }.onSuccess { lyrics = it }
    }

    LaunchedEffect(Unit) {
        while (true) withFrameNanos { livePos = app.player.positionMs }
    }

    val progress = expansion.value.coerceIn(0f, 1f)
    onExpansionChanged(progress)

    BackHandler(enabled = progress > 0.5f) {
        scope.launch {
            expansion.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullW = maxWidth
        val fullH = maxHeight
        val miniH = 68.dp
        val miniHorizontalPad = 12.dp
        val miniBottomMargin = navInset + bottomNavClearance
        val miniTop = fullH - miniBottomMargin - miniH
        val travelPx = with(density) { miniTop.toPx().coerceAtLeast(1f) }

        val curTop = lerp(miniTop, 0.dp, progress)
        val curH = lerp(miniH, fullH, progress)
        val curPadX = lerp(miniHorizontalPad, 0.dp, progress)
        val curCorner = lerp(22.dp, 0.dp, progress)

        fun settle(velocityY: Float) {
            val target = when {
                velocityY < -700f -> 1f
                velocityY > 700f -> 0f
                expansion.value > 0.42f -> 1f
                else -> 0f
            }
            scope.launch {
                expansion.animateTo(target, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
            }
        }

        // Main morphing sheet surface
        Box(
            modifier = Modifier
                .padding(horizontal = curPadX)
                .offset { IntOffset(0, with(density) { curTop.roundToPx() }) }
                .fillMaxWidth()
                .height(curH)
                .shadow(
                    elevation = lerp(16.dp, 0.dp, progress),
                    shape = RoundedCornerShape(curCorner),
                    ambientColor = artColors.accent,
                    spotColor = artColors.primary,
                )
                .clip(RoundedCornerShape(curCorner))
                .background(Color(0xEB131020))
                .border(
                    width = lerp(1.dp, 0.dp, progress),
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f * (1f - progress)),
                            artColors.accent.copy(alpha = 0.35f * (1f - progress)),
                        ),
                    ),
                    shape = RoundedCornerShape(curCorner),
                ),
        ) {
            // Living AGSL Fluid Shader backdrop inside the player (subtle in mini, full glory when expanded)
            FluidBackground(
                colors = artColors.gradient,
                speed = lerp(0.5f, 1.15f, progress),
                reactive = progress > 0.2f,
                dim = lerp(0.45f, 0.24f, progress),
                modifier = Modifier.fillMaxSize(),
            )

            // ─────────────── COLLAPSED MINI-PLAYER CONTENT (fades out early) ───────────────
            val miniAlpha = (1f - progress * 3.2f).coerceIn(0f, 1f)
            if (miniAlpha > 0.005f) {
                val activeLyric = remember(lyrics, livePos / 250) {
                    lyrics.lines.lastOrNull { it.startMs <= livePos + 120 }?.text
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(miniH)
                        .graphicsLayer { alpha = miniAlpha }
                        .pointerInput(travelPx) {
                            val tracker = VelocityTracker()
                            detectVerticalDragGestures(
                                onDragEnd = { settle(tracker.calculateVelocity().y) },
                                onDragCancel = { settle(0f) },
                                onVerticalDrag = { change, dragAmount ->
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                    val next = (expansion.value - dragAmount / travelPx).coerceIn(0f, 1f)
                                    scope.launch { expansion.snapTo(next) }
                                },
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            scope.launch {
                                expansion.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 66.dp, end = 10.dp), // 66.dp leaves room for the shared morphing cover!
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = song.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                text = activeLyric?.takeIf { it.isNotBlank() } ?: "${song.artistText} · ${song.album.name}",
                                color = if (!activeLyric.isNullOrBlank()) artColors.accent else Color.White.copy(alpha = 0.65f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .bounceClick { app.player.toggle() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (playerState.isBuffering) {
                                CircularProgressIndicator(
                                    color = artColors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "播放/暂停",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .bounceClick { app.player.next() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "下一首",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Glowing progress hairline at bottom of MiniPlayer
                    val dur = playerState.durationMs.coerceAtLeast(1L)
                    val frac = (livePos.toFloat() / dur).coerceIn(0f, 1f)
                    Canvas(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(2.5.dp),
                    ) {
                        drawRect(Color.White.copy(alpha = 0.12f))
                        drawRect(
                            Brush.horizontalGradient(listOf(artColors.primary, artColors.accent, Color.White)),
                            size = Size(size.width * frac, size.height),
                        )
                    }
                }
            }

            // ─────────────── FULL-SCREEN PLAYER CONTENT (fades & springs in) ───────────────
            val fullAlpha = ((progress - 0.18f) / 0.82f).coerceIn(0f, 1f)
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

            if (fullAlpha > 0.005f) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullAlpha
                            translationY = (1f - fullAlpha) * 48f
                        }
                        .padding(top = statusInset, bottom = navInset + 12.dp),
                ) {
                    // Drag-to-collapse Header + Segmented Stage Switcher + Visualizer FX Cycler
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(travelPx) {
                                val tracker = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragEnd = { settle(tracker.calculateVelocity().y) },
                                    onDragCancel = { settle(0f) },
                                    onVerticalDrag = { change, dragAmount ->
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        change.consume()
                                        val next = (expansion.value - dragAmount / travelPx).coerceIn(0f, 1f)
                                        scope.launch { expansion.snapTo(next) }
                                    },
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Pill drag handle
                        Box(
                            Modifier
                                .padding(top = 8.dp, bottom = 6.dp)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.35f)),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .glass(CircleShape, alpha = 0.12f)
                                    .bounceClick {
                                        scope.launch {
                                            expansion.animateTo(0f, spring(0.84f, Spring.StiffnessMediumLow))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "收起", tint = Color.White)
                            }

                            // 3-mode stage pill: 黑胶唱机 | 3D全息 | 逐字歌词
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .glass(RoundedCornerShape(50), alpha = 0.12f)
                                    .padding(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val tabs = listOf("黑胶唱机", "3D全息", "流体歌词")
                                val activeTab = when {
                                    pagerState.currentPage == 1 -> 2
                                    showVinyl -> 0
                                    else -> 1
                                }
                                tabs.forEachIndexed { idx, label ->
                                    val selected = activeTab == idx
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                                            .clickable {
                                                when (idx) {
                                                    0 -> {
                                                        showVinyl = true
                                                        scope.launch { pagerState.animateScrollToPage(0) }
                                                    }
                                                    1 -> {
                                                        showVinyl = false
                                                        scope.launch { pagerState.animateScrollToPage(0) }
                                                    }
                                                    2 -> scope.launch { pagerState.animateScrollToPage(1) }
                                                }
                                            }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
                                        )
                                    }
                                }
                            }

                            // Visualizer FX cycler button
                            val vizNames = listOf("星环粒子", "霓虹矩阵", "示波丝带", "纯净关闭")
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .glass(CircleShape, alpha = if (vizMode != 3) 0.20f else 0.08f)
                                    .bounceClick {
                                        vizMode = (vizMode + 1) % 4
                                        app.settings.visualizerStyle = vizMode
                                        app.events.tryEmit("频谱特效：${vizNames[vizMode]}")
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = "切换频谱特效",
                                    tint = if (vizMode != 3) artColors.accent else Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }

                    // Center HorizontalPager: Page 0 = Vinyl/Hologram + Live Lyric Preview, Page 1 = Full Apple-Music Lyrics
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) { page ->
                        if (page == 0) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // Hide interactive stage slightly until morphing shared cover arrives (progress > 0.82f)
                                val stageAlpha = ((progress - 0.72f) / 0.28f).coerceIn(0f, 1f)
                                VinylCoverStage(
                                    coverUrl = song.cover,
                                    isPlaying = playerState.isPlaying,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    showVinyl = showVinyl,
                                    vizMode = vizMode,
                                    onToggleSide = { showVinyl = !showVinyl },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .graphicsLayer { alpha = stageAlpha },
                                )
                                // Live two-line lyric preview below the disc — tap to jump to full lyrics!
                                val curIdx = remember(lyrics, livePos / 150) {
                                    lyrics.lines.indexOfLast { it.startMs <= livePos + 120 }
                                }
                                val curLine = lyrics.lines.getOrNull(curIdx)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 28.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { scope.launch { pagerState.animateScrollToPage(1) } }
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = curLine?.text ?: if (lyrics.lines.isEmpty()) "轻触切换 3D 全息封面 · 左滑进入沉浸流体歌词" else "…",
                                        color = Color.White.copy(alpha = 0.94f),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = curLine?.translation ?: lyrics.lines.getOrNull(curIdx + 1)?.text
                                    if (!sub.isNullOrBlank()) {
                                        Text(
                                            text = sub,
                                            color = Color.White.copy(alpha = 0.52f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            LyricsView(
                                lyrics = lyrics,
                                position = { app.player.positionMs },
                                onSeek = { app.player.seekTo(it) },
                                accent = artColors.accent,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // Bottom Track Metadata + Heart + Waveform Seekbar + Transport Controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.name,
                                        color = Color.White,
                                        fontSize = 23.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f, fill = false).basicMarquee(),
                                    )
                                    if (song.isVip) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(artColors.accent.copy(alpha = 0.25f))
                                                .border(0.8.dp, artColors.accent.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text("VIP", color = artColors.accent, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                }
                                Text(
                                    text = "${song.artistText}  ·  ${song.album.name}",
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }

                            Spacer(Modifier.width(12.dp))
                            val heartScale by animateFloatAsState(
                                targetValue = if (isLiked) 1.18f else 1f,
                                animationSpec = spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium),
                                label = "heart",
                            )
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .graphicsLayer { scaleX = heartScale; scaleY = heartScale }
                                    .clip(CircleShape)
                                    .glass(CircleShape, alpha = if (isLiked) 0.22f else 0.10f)
                                    .bounceClick {
                                        if (!app.session.isLoggedIn) {
                                            app.events.tryEmit("登录网易云账号后即可同步红心歌单")
                                        } else {
                                            scope.launch {
                                                app.session.toggleLike(song.id)
                                                    .onSuccess { liked -> app.events.tryEmit(if (liked) "已加入我喜欢的音乐" else "已取消喜欢") }
                                                    .onFailure { app.events.tryEmit("操作失败：${it.message}") }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "喜欢",
                                    tint = if (isLiked) Color(0xFFFF3B6B) else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        WaveformSeekBar(
                            position = { app.player.positionMs },
                            durationMs = playerState.durationMs,
                            spectrum = spectrum,
                            accent = artColors.accent,
                            qualityLabel = qualityBadge(quality),
                            onQualityClick = { showQuality = true },
                            onSeek = { app.player.seekTo(it) },
                        )

                        Spacer(Modifier.height(16.dp))

                        // Main Transport Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val (modeIcon, modeName) = modeMeta(playerState.repeatMode, playerState.shuffle)
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .bounceClick {
                                        app.player.cycleMode()
                                        app.events.tryEmit("切换模式（当前：$modeName）")
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    modeIcon,
                                    contentDescription = modeName,
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(23.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .glass(CircleShape, alpha = 0.10f)
                                    .bounceClick { app.player.previous() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首", tint = Color.White, modifier = Modifier.size(30.dp))
                            }

                            // Giant Beat-Reactive Neon Play/Pause Orb
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .graphicsLayer {
                                        spectrum.frame
                                        val s = 1f + spectrum.pulse * 0.08f
                                        scaleX = s; scaleY = s
                                    }
                                    .shadow(24.dp, CircleShape, ambientColor = artColors.accent, spotColor = artColors.accent)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color.White, artColors.accent.copy(alpha = 0.85f)),
                                            start = Offset.Zero,
                                            end = Offset(180f, 180f),
                                        ),
                                    )
                                    .bounceClick(scaleDown = 0.88f) { app.player.toggle() },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (playerState.isBuffering) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF120A24),
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(30.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "播放/暂停",
                                        tint = Color(0xFF110C1D),
                                        modifier = Modifier.size(38.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .glass(CircleShape, alpha = 0.10f)
                                    .bounceClick { app.player.next() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "下一首", tint = Color.White, modifier = Modifier.size(30.dp))
                            }

                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .bounceClick { showQueue = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = "播放列表",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }
            }

            // ─────────────── SHARED-ELEMENT MORPHING ARTWORK OVERLAY (0f .. 0.84f) ───────────────
            // Interpolates smoothly from the 48.dp mini thumbnail at (10.dp, 10.dp) to the center hero stage!
            if (progress < 0.86f) {
                val targetSize = (fullW * 0.56f).coerceAtMost(240.dp)
                val targetX = (fullW - targetSize) / 2f
                val targetY = statusInset + 108.dp
                val t = (progress / 0.78f).coerceIn(0f, 1f)
                val handoffAlpha = if (progress < 0.72f) 1f else (1f - (progress - 0.72f) / 0.14f).coerceIn(0f, 1f)

                val morphSize = lerp(48.dp, targetSize, t)
                val morphX = lerp(10.dp, targetX, t)
                val morphY = lerp(10.dp, targetY, t)
                val morphCorner = if (showVinyl) lerp(14.dp, morphSize / 2, t) else lerp(14.dp, 24.dp, t)

                Box(
                    modifier = Modifier
                        .offset(x = morphX, y = morphY)
                        .size(morphSize)
                        .graphicsLayer { alpha = handoffAlpha }
                        .shadow(lerp(6.dp, 22.dp, t), RoundedCornerShape(morphCorner), spotColor = artColors.accent)
                        .clip(RoundedCornerShape(morphCorner))
                        .background(artColors.deep)
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(morphCorner)),
                ) {
                    AsyncImage(
                        model = song.cover?.let { "$it?param=500y500" },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (t < 0.25f && playerState.isPlaying) {
                        // Subtle audio glow pulse on mini cover
                        Canvas(Modifier.fillMaxSize()) {
                            spectrum.frame
                            drawCircle(
                                artColors.accent.copy(alpha = 0.25f * spectrum.pulse),
                                blendMode = BlendMode.Plus,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQueue) {
        QueueSheet(
            state = playerState,
            accent = artColors.accent,
            onSelect = { app.player.skipTo(it) },
            onRemove = { app.player.removeAt(it) },
            onCycleMode = { app.player.cycleMode() },
            onDismiss = { showQueue = false },
        )
    }

    if (showQuality) {
        QualityDialog(
            current = quality,
            accent = artColors.accent,
            onSelect = { q ->
                app.settings.quality = q
                app.events.tryEmit("音质已切换至 ${qualityBadge(q)}")
            },
            onDismiss = { showQuality = false },
        )
    }
}
