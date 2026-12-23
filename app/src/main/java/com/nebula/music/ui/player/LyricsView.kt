package com.nebula.music.ui.player

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.data.model.LyricLine
import com.nebula.music.data.model.Lyrics
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min

private data class JumpEvent(val id: Int, val index: Int, val deltaPx: Float, val atNanos: Long)

/**
 * Resolves secondary lyric text lines according to user preference:
 *  0: Translation, 1: Romanization, 2: Both, 3: Original only.
 */
fun LyricLine.secondaryLines(subMode: Int): List<String> = buildList {
    when (subMode) {
        0 -> translation?.takeIf { it.isNotBlank() }?.let(::add)
        1 -> romanization?.takeIf { it.isNotBlank() }?.let(::add)
        2 -> {
            romanization?.takeIf { it.isNotBlank() }?.let(::add)
            translation?.takeIf { it.isNotBlank() }?.let(::add)
        }
        else -> Unit
    }
}

/** Number of characters (fractional) sung so far in this line. */
fun sungChars(line: LyricLine, pos: Long): Float {
    var acc = 0f
    for (w in line.words) {
        val len = w.text.length
        when {
            pos >= w.startMs + w.durationMs -> acc += len
            pos >= w.startMs -> return acc + len * ((pos - w.startMs).toFloat() / w.durationMs.coerceAtLeast(1))
            else -> return acc
        }
    }
    return acc
}

/** Normalized 0..1 progress through the currently sung lyric line. */
fun lineProgress(line: LyricLine, pos: Long): Float {
    val total = line.text.length.coerceAtLeast(1)
    return (sungChars(line, pos) / total).coerceIn(0f, 1f)
}

/**
 * Apple-Music-like lyrics:
 *  - lines spring into place one after another (staggered wave), not a rigid scroll
 *  - depth-of-field: lines blur/scale/dim with distance from the active line (RenderEffect blur)
 *  - active line fills word-by-word with a soft gradient edge, synced per frame
 *  - breathing "…" dots during long instrumental gaps
 *  - supports Translation / Romanization / Both / Original-only + live lyric time offset
 */
@Composable
fun LyricsView(
    lyrics: Lyrics,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    fontSize: Int = 30,
    subMode: Int = 0,
    offsetMs: Long = 0L,
    inChorus: Boolean = false,
) {
    if (lyrics.lines.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("纯音乐 · 请欣赏", color = Color.White.copy(alpha = 0.7f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    val lines = lyrics.lines
    val listState = rememberLazyListState()
    var current by remember(lyrics) { mutableIntStateOf(-1) }
    var jump by remember { mutableStateOf(JumpEvent(0, 0, 0f, 0L)) }
    var userScrollUntil by remember { mutableLongStateOf(0L) }
    val frame = remember { mutableLongStateOf(0L) }
    val pos by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)

    val adjustedPos: () -> Long = { (pos() + curOffset).coerceAtLeast(0L) }

    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                userScrollUntil = System.nanoTime() + 3_000_000_000L
            }
        },
    ) {
        val anchorPx = constraints.maxHeight * 0.28f
        val density = LocalDensity.current
        val topPad = with(density) { anchorPx.toDp() }
        val bottomPad = with(density) { (constraints.maxHeight * 0.65f).toDp() }

        LaunchedEffect(lyrics) {
            while (true) withFrameNanos { now ->
                frame.longValue = now
                val p = adjustedPos()
                var idx = lines.indexOfLast { it.startMs <= p + 120 }
                if (idx < 0) idx = 0
                if (idx != current) {
                    val following = now > userScrollUntil
                    val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                    val delta = info?.let { it.offset.toFloat() } ?: 0f
                    current = idx
                    if (following) jump = JumpEvent(jump.id + 1, idx, delta, now)
                }
            }
        }
        LaunchedEffect(jump.id) {
            if (jump.id > 0) {
                if (abs(jump.deltaPx) < 1f || listState.layoutInfo.visibleItemsInfo.none { it.index == jump.index }) {
                    listState.animateScrollToItem(jump.index)
                } else listState.scrollToItem(jump.index)
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(500)
                if (userScrollUntil != 0L && System.nanoTime() > userScrollUntil && !listState.isScrollInProgress) {
                    userScrollUntil = 0L
                    if (current >= 0) listState.animateScrollToItem(current)
                }
            }
        }

        val browsing = userScrollUntil != 0L
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines, key = { i, l -> "${l.startMs}_$i" }) { i, line ->
                val prevEnd = if (i == 0) 0L else lines[i - 1].endMs
                val hasGap = line.startMs - prevEnd > 4500
                LyricLineItem(
                    line = line,
                    index = i,
                    current = current,
                    jump = jump,
                    browsing = browsing,
                    frame = { frame.longValue },
                    position = adjustedPos,
                    gapStart = if (hasGap) prevEnd else null,
                    accent = accent,
                    fontSize = fontSize,
                    subMode = subMode,
                    inChorus = inChorus,
                    onClick = { onSeek((line.startMs - curOffset).coerceAtLeast(0L)); userScrollUntil = 0L },
                )
            }
        }
    }
}

@Composable
private fun LyricLineItem(
    line: LyricLine,
    index: Int,
    current: Int,
    jump: JumpEvent,
    browsing: Boolean,
    frame: () -> Long,
    position: () -> Long,
    gapStart: Long?,
    accent: Color,
    fontSize: Int,
    subMode: Int,
    inChorus: Boolean,
    onClick: () -> Unit,
) {
    val distance = if (current < 0) 3 else abs(index - current)
    val isActive = index == current
    val offset = remember { Animatable(0f) }

    LaunchedEffect(jump.id) {
        if (jump.id == 0 || System.nanoTime() - jump.atNanos > 600_000_000L) return@LaunchedEffect
        offset.snapTo(jump.deltaPx)
        val stagger = (index - jump.index + 1).coerceIn(0, 10) * 42L
        if (stagger > 0) delay(stagger)
        offset.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow))
    }

    val blurTarget = if (browsing || isActive) 0f else min(distance.toFloat(), 4f) * 1.6f
    val blurAnim by animateFloatAsState(blurTarget, tween(500), label = "blur")
    val scaleAnim by animateFloatAsState(
        if (isActive) (if (inChorus) 1.03f else 1f) else 0.94f,
        spring(0.7f, Spring.StiffnessLow),
        label = "scale",
    )
    val alphaAnim by animateFloatAsState(
        when { isActive -> 1f; browsing -> 0.6f; else -> (0.55f - distance * 0.07f).coerceAtLeast(0.18f) },
        tween(400), label = "alpha",
    )
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = offset.value
                scaleX = scaleAnim; scaleY = scaleAnim
                alpha = alphaAnim
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .then(if (Build.VERSION.SDK_INT >= 31 && blurAnim > 0.3f) Modifier.blur(blurAnim.dp) else Modifier)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 12.dp),
    ) {
        if (gapStart != null) {
            InterludeDots(active = isActive || index == current + 1, gapStart, line.startMs, position, frame, accent)
        }
        Text(
            text = line.text,
            onTextLayout = { layout = it },
            style = TextStyle(
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.25).sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                shadow = if (isActive) Shadow(accent.copy(alpha = if (inChorus) 0.85f else 0.55f), Offset.Zero, if (inChorus) 38f else 28f) else null,
            ),
            modifier = Modifier.drawWithContent {
                val l = layout
                if (!isActive || l == null) {
                    drawContent()
                    return@drawWithContent
                }
                frame() // subscribe to per-frame invalidation
                val chars = sungChars(line, position())
                val bounds = Rect(Offset.Zero, size)
                drawIntoCanvas { c ->
                    c.saveLayer(bounds, Paint().apply { alpha = 0.32f }); drawContent(); c.restore()
                    c.saveLayer(bounds, Paint())
                    drawContent()
                    val fade = 22.dp.toPx()
                    for (ln in 0 until l.lineCount) {
                        val s = l.getLineStart(ln); val e = l.getLineEnd(ln, visibleEnd = true)
                        val top = l.getLineTop(ln); val bottom = l.getLineBottom(ln)
                        val left = l.getLineLeft(ln); val right = l.getLineRight(ln)
                        val x: Float = when {
                            chars >= e -> continue
                            chars <= s -> left - fade
                            else -> {
                                val ci = chars.toInt().coerceIn(s, e - 1)
                                val box = l.getBoundingBox(ci)
                                box.left + box.width * (chars - ci)
                            }
                        }
                        drawRect(
                            Brush.horizontalGradient(
                                0f to Color.Transparent, 1f to Color.Black,
                                startX = x - fade / 2, endX = x + fade / 2,
                            ),
                            topLeft = Offset(x - fade / 2, top),
                            size = Size(right - x + fade + 4f, bottom - top),
                            blendMode = BlendMode.DstOut,
                        )
                    }
                    c.restore()
                }
            },
        )
        val subs = line.secondaryLines(subMode)
        subs.forEachIndexed { subIdx, subText ->
            Text(
                subText,
                color = if (subMode == 2 && subIdx == 0) accent.copy(alpha = if (isActive) 0.85f else 0.50f) else Color.White.copy(alpha = if (isActive) 0.78f else 0.50f),
                fontSize = (fontSize * (if (subMode == 2 && subIdx == 0) 0.46 else 0.54)).sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun InterludeDots(active: Boolean, start: Long, end: Long, position: () -> Long, frame: () -> Long, accent: Color) {
    val breathe = rememberInfiniteTransition(label = "breathe")
    val s by breathe.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
    Row(
        Modifier.height(if (active) 34.dp else 0.dp).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!active) return@Row
        repeat(3) { i ->
            Canvas(Modifier.size(12.dp).graphicsLayer { scaleX = s; scaleY = s }) {
                frame()
                val p = ((position() - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
                val local = ((p * 3f) - i).coerceIn(0f, 1f)
                drawCircle(Color.White.copy(alpha = 0.25f + 0.75f * local))
                if (local > 0f) drawCircle(accent.copy(alpha = 0.4f * local), radius = size.minDimension, blendMode = BlendMode.Plus)
            }
        }
        Box(Modifier.width(4.dp))
    }
}

@Suppress("unused")
private val centered = TextAlign.Start
