package com.nebula.music.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import com.nebula.music.data.model.ChorusRange
import com.nebula.music.data.model.Lyrics
import com.nebula.music.playback.PlayerUiState
import com.nebula.music.playback.nextPlayMode
import com.nebula.music.ui.fx.BackgroundEngine
import com.nebula.music.ui.fx.InteractiveFxOverlay
import com.nebula.music.ui.fx.MultiEngineBackground
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.TiltState
import com.nebula.music.ui.fx.bounceClick
import com.nebula.music.ui.fx.glass
import com.nebula.music.ui.fx.observeTouchRipples
import com.nebula.music.ui.fx.rememberTouchRippleController
import com.nebula.music.ui.theme.ArtColors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Computes clamped 0..1 sheet expansion progress from stationary root/screen Y coordinates. */
internal fun computeSheetDragProgress(
    startProgress: Float,
    startScreenY: Float,
    currentScreenY: Float,
    travelPx: Float,
): Float {
    val safeTravel = travelPx.coerceAtLeast(1f)
    return (startProgress - (currentScreenY - startScreenY) / safeTravel).coerceIn(0f, 1f)
}

/** Resolves final sheet settle target (0f collapsed, 1f expanded) from current progress & fling velocity. */
internal fun settleSheetTarget(progress: Float, velocityY: Float): Float = when {
    velocityY < -650f -> 1f
    velocityY > 650f -> 0f
    progress > 0.42f -> 1f
    else -> 0f
}

/**
 * Gesture-driven morphing player container:
 *  - expansion = 0f : Floating frosted-glass MiniPlayer hovering above the bottom nav pill
 *  - expansion = 1f : Full-Screen Director Stage with 9 switchable Lyric PV / 3D / AGSL Blackhole stages
 *                     freely mixed with 6 AGSL Background Shaders, NetEase Chorus Climax Overdrive,
 *                     Touch Harmonic Shockwaves, Beat Lens-Tear, and Zen Wallpaper Mode!
 */
@Composable
fun ExpandablePlayerSheet(
    app: NebulaApp,
    playerState: PlayerUiState,
    chorusRanges: List<ChorusRange>,
    inChorus: Boolean,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    bottomNavClearance: Dp,
    expansion: Animatable<Float, *>,
) {
    val song = playerState.song ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val likedIds by app.session.liked.collectAsState()
    val quality by app.settings.qualityFlow.collectAsState()
    val stageKey by app.settings.stageModeFlow.collectAsState()
    val bgKey by app.settings.backgroundModeFlow.collectAsState()
    val vizMode by app.settings.visualizerStyleFlow.collectAsState()
    val beatLensFx by app.settings.beatLensFxFlow.collectAsState()
    val touchRippleFx by app.settings.touchRippleFxFlow.collectAsState()
    val lyricSubMode by app.settings.lyricSubModeFlow.collectAsState()
    val lyricOffsetMs by app.settings.lyricOffsetFlow.collectAsState()

    val stageMode = StageMode.fromKey(stageKey)
    val bgEngine = BackgroundEngine.fromKey(bgKey)
    val isLiked = song.id in likedIds
    val ripples = rememberTouchRippleController()

    var lyrics by remember(song.id) { mutableStateOf(Lyrics.EMPTY) }
    var showQueue by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var zenMode by remember { mutableStateOf(false) }
    var showZenHint by remember { mutableStateOf(false) }

    LaunchedEffect(song.id) {
        lyrics = Lyrics.EMPTY
        runCatching { app.api.lyrics(song.id) }.onSuccess { lyrics = it }
    }

    LaunchedEffect(zenMode) {
        if (zenMode) {
            showZenHint = true
            delay(2400)
            showZenHint = false
        } else {
            showZenHint = false
        }
    }

    val progress = expansion.value.coerceIn(0f, 1f)

    // Exit Zen mode first, then collapse player sheet on Back button
    BackHandler(enabled = zenMode || progress > 0.5f) {
        if (zenMode) {
            zenMode = false
        } else {
            scope.launch {
                expansion.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val chromeAlpha by animateFloatAsState(
        targetValue = if (zenMode) 0f else 1f,
        animationSpec = tween(420),
        label = "zen_chrome",
    )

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

        val sheetTopInRoot = remember { floatArrayOf(0f) }
        var isDraggingSheet by remember { mutableStateOf(false) }

        fun settle(velocityY: Float) {
            isDraggingSheet = false
            val target = settleSheetTarget(expansion.value, velocityY)
            if (target < 0.5f) zenMode = false
            scope.launch {
                expansion.animateTo(target, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
            }
        }

        // Safety net: never leave the sheet stranded mid-transition if a pointer stream cancels
        LaunchedEffect(isDraggingSheet, expansion.isRunning) {
            if (!isDraggingSheet && !expansion.isRunning && expansion.value in 0.001f..0.999f) {
                settle(0f)
            }
        }

        // Main morphing sheet surface (persistent container owns vertical drag so gesture never unmounts mid-drag)
        Box(
            modifier = Modifier
                .padding(horizontal = curPadX)
                .offset { IntOffset(0, with(density) { curTop.roundToPx() }) }
                .fillMaxWidth()
                .height(curH)
                .onGloballyPositioned { sheetTopInRoot[0] = it.positionInRoot().y }
                .pointerInput(travelPx) {
                    var startProgress = 0f
                    var startScreenY = 0f
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            isDraggingSheet = true
                            startProgress = expansion.value
                            startScreenY = sheetTopInRoot[0] + startOffset.y
                            tracker.resetTracking()
                        },
                        onDragEnd = { settle(tracker.calculateVelocity().y) },
                        onDragCancel = { settle(0f) },
                        onVerticalDrag = { change, _ ->
                            val screenY = sheetTopInRoot[0] + change.position.y
                            tracker.addPosition(change.uptimeMillis, Offset(0f, screenY))
                            change.consume()
                            val next = computeSheetDragProgress(startProgress, startScreenY, screenY, travelPx)
                            scope.launch(start = CoroutineStart.UNDISPATCHED) { expansion.snapTo(next) }
                        },
                    )
                }
                .shadow(
                    elevation = lerp(16.dp, 0.dp, progress),
                    shape = RoundedCornerShape(curCorner),
                    ambientColor = artColors.accent,
                    spotColor = artColors.primary,
                )
                .clip(RoundedCornerShape(curCorner))
                .background(artColors.deep.copy(alpha = 0.92f))
                .border(
                    width = lerp(1.dp, 0.dp, progress),
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f * (1f - progress)),
                            artColors.accent.copy(alpha = 0.35f * (1f - progress)),
                        ),
                    ),
                    shape = RoundedCornerShape(curCorner),
                )
                .observeTouchRipples(enabled = touchRippleFx && progress > 0.8f, controller = ripples),
        ) {
            // Decoupled Multi-Engine AGSL Background (only active while expanding/expanded so mini-player stays lightweight)
            if (progress > 0.02f) {
                MultiEngineBackground(
                    engine = if (progress > 0.2f) bgEngine else BackgroundEngine.FLUID,
                    artColors = artColors,
                    coverUrl = song.cover,
                    spectrum = spectrum,
                    tilt = tilt,
                    dim = lerp(0.45f, if (zenMode) 0.14f else 0.24f, progress),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    artColors.deep.copy(alpha = 0.84f),
                                    artColors.primary.copy(alpha = 0.28f),
                                    artColors.deep.copy(alpha = 0.88f),
                                ),
                            ),
                        ),
                )
            }

            // ─────────────── COLLAPSED MINI-PLAYER CONTENT ───────────────
            val miniAlpha = (1f - progress * 3.2f).coerceIn(0f, 1f)
            if (miniAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(miniH)
                        .graphicsLayer { alpha = miniAlpha }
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
                            .padding(start = 66.dp, end = 8.dp),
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
                            MiniPlayerLyricSubtitle(
                                lyrics = lyrics,
                                position = { app.player.positionMs },
                                offsetMs = lyricOffsetMs,
                                isPlaying = playerState.isPlaying,
                                fallback = "${song.artistText} · ${song.album.name}",
                                accent = artColors.accent,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .bounceClick { app.player.previous() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "上一首",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .bounceClick { app.player.toggle() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (playerState.isBuffering) {
                                CircularProgressIndicator(
                                    color = artColors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(19.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "播放/暂停",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .bounceClick { app.player.next() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "下一首",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }

                    val dur = playerState.durationMs.coerceAtLeast(1L)
                    Canvas(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(2.5.dp),
                    ) {
                        spectrum.frame
                        val frac = (app.player.positionMs.toFloat() / dur).coerceIn(0f, 1f)
                        drawRect(Color.White.copy(alpha = 0.12f))
                        drawRect(
                            Brush.horizontalGradient(listOf(artColors.primary, artColors.accent, Color.White)),
                            size = Size(size.width * frac, size.height),
                        )
                    }
                }
            }

            // ─────────────── FULL-SCREEN DIRECTOR STAGE & CHROME ───────────────
            val fullAlpha = ((progress - 0.18f) / 0.82f).coerceIn(0f, 1f)
            if (fullAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fullAlpha
                            translationY = (1f - fullAlpha) * 44f
                        },
                ) {
                    // Full-bleed stage layer: visual effects fill edge-to-edge while contentPadding keeps lyrics clear of chrome
                    val stageAlpha = ((progress - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    val stageTopPad = if (zenMode) statusInset else statusInset + 84.dp
                    val stageBottomPad = if (zenMode) navInset + 16.dp else navInset + 228.dp
                    val stagePadding = PaddingValues(top = stageTopPad, bottom = stageBottomPad)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = stageAlpha },
                    ) {
                        AnimatedContent(
                            targetState = stageMode,
                            transitionSpec = {
                                (fadeIn(tween(340)) + scaleIn(initialScale = 0.96f)) togetherWith
                                    (fadeOut(tween(240)) + scaleOut(targetScale = 1.03f))
                            },
                            label = "director_stage",
                            modifier = Modifier.fillMaxSize(),
                        ) { mode ->
                            when (mode) {
                                StageMode.VINYL, StageMode.HOLOGRAM -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(stagePadding),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        VinylCoverStage(
                                            coverUrl = song.cover,
                                            isPlaying = playerState.isPlaying,
                                            artColors = artColors,
                                            spectrum = spectrum,
                                            tilt = tilt,
                                            showVinyl = mode == StageMode.VINYL,
                                            vizMode = vizMode,
                                            onToggleSide = {
                                                app.settings.stageMode =
                                                    if (mode == StageMode.VINYL) StageMode.HOLOGRAM.key else StageMode.VINYL.key
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                        )
                                        // Live lyric preview strip — tap to jump into Classic Fluid Lyrics!
                                        LiveLyricPreviewStrip(
                                            lyrics = lyrics,
                                            position = { app.player.positionMs },
                                            offsetMs = lyricOffsetMs,
                                            isPlaying = playerState.isPlaying,
                                            subMode = lyricSubMode,
                                            onClick = { app.settings.stageMode = StageMode.CLASSIC.key },
                                        )
                                    }
                                }

                                StageMode.CLASSIC -> LyricsView(
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    onSeek = { app.player.seekTo(it) },
                                    accent = artColors.accent,
                                    subMode = lyricSubMode,
                                    offsetMs = lyricOffsetMs,
                                    inChorus = inChorus,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(stagePadding),
                                )

                                StageMode.BEAMS -> BeamsLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    tilt = tilt,
                                    onSeek = { app.player.seekTo(it) },
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                StageMode.RAIN_FOG -> RainFogLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    tilt = tilt,
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                StageMode.HANABI -> HanabiLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                StageMode.CLOCKWORK -> ClockworkLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                StageMode.TYPOGRAPHY -> TypographyLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    tilt = tilt,
                                    inChorus = inChorus,
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                StageMode.BLACKHOLE -> BlackholeLyricStage(
                                    song = song,
                                    lyrics = lyrics,
                                    position = { app.player.positionMs },
                                    offsetMs = lyricOffsetMs,
                                    subMode = lyricSubMode,
                                    artColors = artColors,
                                    spectrum = spectrum,
                                    tilt = tilt,
                                    inChorus = inChorus,
                                    contentPadding = stagePadding,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    // Reliable full-screen tap-to-exit overlay when in Zen Wallpaper Mode
                    if (zenMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(onTap = { zenMode = false })
                                },
                        )
                    }

                    // ── TOP CHROME: Drag Handle + Scrollable 9-Stage Bar + BG Cycler + FX Console ──
                    if (chromeAlpha > 0.01f) {
                        val stageRowState = rememberLazyListState()
                        LaunchedEffect(stageMode) {
                            val idx = StageMode.entries.indexOf(stageMode).coerceAtLeast(0)
                            runCatching { stageRowState.animateScrollToItem((idx - 1).coerceAtLeast(0)) }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(top = statusInset)
                                .graphicsLayer { alpha = chromeAlpha },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .padding(top = 8.dp, bottom = 8.dp)
                                    .width(42.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.38f)),
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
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

                                Spacer(Modifier.width(8.dp))

                                // Scrollable 9-Stage Director Ribbon with smooth edge fade (no harshly sliced text)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(50))
                                        .glass(RoundedCornerShape(50), alpha = 0.10f)
                                        .padding(vertical = 3.dp),
                                ) {
                                    LazyRow(
                                        state = stageRowState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                            .drawWithContent {
                                                drawContent()
                                                val fadePx = 26.dp.toPx()
                                                if (stageRowState.canScrollBackward) {
                                                    drawRect(
                                                        brush = Brush.horizontalGradient(
                                                            listOf(Color.Black, Color.Transparent),
                                                            startX = 0f,
                                                            endX = fadePx,
                                                        ),
                                                        size = Size(fadePx, size.height),
                                                        blendMode = BlendMode.DstOut,
                                                    )
                                                }
                                                if (stageRowState.canScrollForward) {
                                                    drawRect(
                                                        brush = Brush.horizontalGradient(
                                                            listOf(Color.Transparent, Color.Black),
                                                            startX = size.width - fadePx,
                                                            endX = size.width,
                                                        ),
                                                        topLeft = Offset(size.width - fadePx, 0f),
                                                        size = Size(fadePx, size.height),
                                                        blendMode = BlendMode.DstOut,
                                                    )
                                                }
                                            },
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        itemsIndexed(StageMode.entries) { _, item ->
                                            val sel = item == stageMode
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(if (sel) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                                    .clickable { app.settings.stageMode = item.key }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    text = item.label,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = if (sel) Color.White else Color.White.copy(alpha = 0.65f),
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.width(8.dp))

                                // Quick Background Shader Cycler
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .glass(CircleShape, alpha = 0.14f)
                                        .bounceClick {
                                            val all = BackgroundEngine.entries
                                            val next = all[(all.indexOf(bgEngine) + 1) % all.size]
                                            app.settings.backgroundMode = next.key
                                            app.events.tryEmit("背景着色器：${next.label} · ${next.subtitle}")
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Layers,
                                        contentDescription = "切换背景引擎",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }

                                Spacer(Modifier.width(6.dp))

                                // Director FX Console Launcher
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .glass(CircleShape, alpha = 0.20f, rim = 0.36f)
                                        .bounceClick { showConsole = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        contentDescription = "导演视觉调音台",
                                        tint = artColors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        // ── BOTTOM CHROME: Track Info + Heart + Zen + Chorus SeekBar + Transport ──
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = navInset + 12.dp)
                                .graphicsLayer { alpha = chromeAlpha },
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
                                            fontSize = 22.sp,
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
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }

                                Spacer(Modifier.width(8.dp))

                                // Quick Zen Wallpaper Mode Button
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .glass(CircleShape, alpha = 0.10f)
                                        .bounceClick { zenMode = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Fullscreen,
                                        contentDescription = "纯享壁纸模式",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Spacer(Modifier.width(8.dp))

                                val heartScale by animateFloatAsState(
                                    targetValue = if (isLiked) 1.18f else 1f,
                                    animationSpec = spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium),
                                    label = "heart",
                                )
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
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
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))

                            WaveformSeekBar(
                                position = { app.player.positionMs },
                                durationMs = playerState.durationMs,
                                chorusRanges = chorusRanges,
                                inChorus = inChorus,
                                spectrum = spectrum,
                                accent = artColors.accent,
                                qualityLabel = qualityBadge(quality),
                                onQualityClick = { showQuality = true },
                                onJumpChorus = chorusRanges.firstOrNull()?.let { first ->
                                    {
                                        // Jump to next upcoming chorus or loop back to the first climax
                                        val cur = app.player.positionMs
                                        val target = chorusRanges.firstOrNull { it.startMs > cur + 1500 } ?: first
                                        app.player.seekTo(target.startMs)
                                        app.events.tryEmit("✦ 已空降副歌高潮 (${formatMs(target.startMs)})")
                                    }
                                },
                                onSeek = { app.player.seekTo(it) },
                            )

                            Spacer(Modifier.height(14.dp))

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
                                            val (nextRepeat, nextShuffle) = nextPlayMode(playerState.repeatMode, playerState.shuffle)
                                            val (_, nextName) = modeMeta(nextRepeat, nextShuffle)
                                            app.player.cycleMode()
                                            app.events.tryEmit("播放模式：$nextName")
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
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .glass(CircleShape, alpha = 0.10f)
                                        .bounceClick { app.player.previous() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首", tint = Color.White, modifier = Modifier.size(28.dp))
                                }

                                // Giant Beat-Reactive Neon Play/Pause Orb with soft radial breathing aura
                                Box(
                                    modifier = Modifier.size(72.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.requiredSize(116.dp)) {
                                        spectrum.frame
                                        val energyGlow = (spectrum.kickPulse * 0.65f + spectrum.bass * 0.45f) *
                                            spectrum.drive.coerceAtMost(1.35f)
                                        val rad = size.minDimension * (0.34f + energyGlow.coerceIn(0f, 1.2f) * 0.16f)
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                listOf(
                                                    artColors.accent.copy(alpha = (0.28f + energyGlow * 0.34f).coerceIn(0f, 0.72f)),
                                                    artColors.primary.copy(alpha = (0.10f + energyGlow * 0.16f).coerceIn(0f, 0.36f)),
                                                    Color.Transparent,
                                                ),
                                                center = center,
                                                radius = rad,
                                            ),
                                            radius = rad,
                                            center = center,
                                            blendMode = BlendMode.Plus,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .graphicsLayer {
                                                spectrum.frame
                                                val s = 1f + (spectrum.kickPulse * 0.068f + spectrum.bass * 0.024f) *
                                                    spectrum.drive.coerceAtMost(1.35f)
                                                scaleX = s; scaleY = s
                                            }
                                            .shadow(20.dp, CircleShape, ambientColor = artColors.accent, spotColor = artColors.accent)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color.White, artColors.accent.copy(alpha = 0.85f)),
                                                    start = Offset.Zero,
                                                    end = Offset.Infinite,
                                                ),
                                            )
                                            .bounceClick(scaleDown = 0.88f) { app.player.toggle() },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (playerState.isBuffering) {
                                            CircularProgressIndicator(
                                                color = Color(0xFF120A24),
                                                strokeWidth = 3.dp,
                                                modifier = Modifier.size(28.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = "播放/暂停",
                                                tint = Color(0xFF110C1D),
                                                modifier = Modifier.size(36.dp),
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .glass(CircleShape, alpha = 0.10f)
                                        .bounceClick { app.player.next() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一首", tint = Color.White, modifier = Modifier.size(28.dp))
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

                    // Transient hint pill when entering Zen Wallpaper Mode
                    AnimatedVisibility(
                        visible = showZenHint,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = navInset + 28.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text("纯享壁纸模式 · 轻触任意处恢复控制", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        }
                    }

                    // Global non-blocking Touch Harmonic Shockwave + Beat Chromatic Lens-Tear FX overlay
                    if (progress > 0.7f) {
                        InteractiveFxOverlay(
                            spectrum = spectrum,
                            artColors = artColors,
                            ripples = ripples,
                            beatLensEnabled = beatLensFx,
                            touchRipplesEnabled = touchRippleFx,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // ─────────────── SHARED-ELEMENT MORPHING ARTWORK OVERLAY (0f .. 0.84f) ───────────────
            if (progress < 0.86f) {
                val isCircleStage = stageMode == StageMode.VINYL || stageMode == StageMode.BLACKHOLE || stageMode == StageMode.CLOCKWORK
                val targetSize = (fullW * 0.54f).coerceAtMost(236.dp)
                val targetX = (fullW - targetSize) / 2f
                val targetY = statusInset + 108.dp
                val t = (progress / 0.78f).coerceIn(0f, 1f)
                val handoffAlpha = if (progress < 0.72f) 1f else (1f - (progress - 0.72f) / 0.14f).coerceIn(0f, 1f)

                val morphSize = lerp(48.dp, targetSize, t)
                val morphX = lerp(10.dp, targetX, t)
                val morphY = lerp(10.dp, targetY, t)
                val morphCorner = if (isCircleStage) lerp(14.dp, morphSize / 2, t) else lerp(14.dp, 24.dp, t)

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
                        Canvas(Modifier.fillMaxSize()) {
                            spectrum.frame
                            val glow = (0.40f * spectrum.bass + 0.60f * spectrum.pulse).coerceIn(0f, 1f)
                            drawRect(
                                brush = Brush.radialGradient(
                                    listOf(
                                        artColors.accent.copy(alpha = 0.20f * glow),
                                        artColors.accent.copy(alpha = 0.06f * glow),
                                    ),
                                    center = center,
                                    radius = size.maxDimension * 0.78f,
                                ),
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

    if (showConsole) {
        FxConsoleSheet(
            app = app,
            accent = artColors.accent,
            onEnterZenMode = { zenMode = true },
            onDismiss = { showConsole = false },
        )
    }
}

/** Isolated mini-player lyric subtitle: only recomposes when the active lyric line changes. */
@Composable
private fun MiniPlayerLyricSubtitle(
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    isPlaying: Boolean,
    fallback: String,
    accent: Color,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    var activeIdx by remember(lyrics) { mutableIntStateOf(-1) }

    LaunchedEffect(lyrics, isPlaying) {
        if (lyrics.lines.isEmpty()) {
            activeIdx = -1
            return@LaunchedEffect
        }
        while (true) {
            val adj = (posGetter() + curOffset).coerceAtLeast(0L)
            val idx = lyrics.lines.indexOfLast { it.startMs <= adj + 120 }
            if (idx != activeIdx) activeIdx = idx
            delay(if (isPlaying) 250L else 700L)
        }
    }

    val activeLyric = lyrics.lines.getOrNull(activeIdx)?.text?.takeIf { it.isNotBlank() }
    Text(
        text = activeLyric ?: fallback,
        color = if (activeLyric != null) accent else Color.White.copy(alpha = 0.65f),
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Isolated vinyl/hologram lyric preview strip: only recomposes when the active lyric line changes. */
@Composable
private fun LiveLyricPreviewStrip(
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    isPlaying: Boolean,
    subMode: Int,
    onClick: () -> Unit,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    var activeIdx by remember(lyrics) { mutableIntStateOf(-1) }

    LaunchedEffect(lyrics, isPlaying) {
        if (lyrics.lines.isEmpty()) {
            activeIdx = -1
            return@LaunchedEffect
        }
        while (true) {
            val adj = (posGetter() + curOffset).coerceAtLeast(0L)
            val idx = lyrics.lines.indexOfLast { it.startMs <= adj + 120 }
            if (idx != activeIdx) activeIdx = idx
            delay(if (isPlaying) 200L else 600L)
        }
    }

    val curLine = lyrics.lines.getOrNull(activeIdx)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = curLine?.text ?: "轻触翻转 3D 全息 · 顶部可切换 9 种导演舞台",
            color = Color.White.copy(alpha = 0.94f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = curLine?.secondaryLines(subMode)?.firstOrNull()
            ?: lyrics.lines.getOrNull(activeIdx + 1)?.text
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
