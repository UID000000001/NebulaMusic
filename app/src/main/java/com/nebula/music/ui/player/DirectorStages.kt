package com.nebula.music.ui.player

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.data.model.LyricLine
import com.nebula.music.data.model.Lyrics
import com.nebula.music.data.model.Song
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.TiltState
import com.nebula.music.ui.theme.ArtColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * All 9 selectable visual Director Stages in Nebula Music.
 * Freely combinable with any of the 6 AGSL Background Engines!
 */
enum class StageMode(val key: String, val label: String, val subtitle: String, val badge: String) {
    VINYL("vinyl", "黑胶唱机", "机械唱臂 · 搓盘星环", "3D"),
    HOLOGRAM("hologram", "3D全息", "陀螺仪彩虹镭射封面", "3D"),
    CLASSIC("classic", "流体歌词", "逐字扫光 · 弹簧景深", "PV"),
    BEAMS("beams", "绘光舞台", "体积光柱 · 聚光照词", "PV"),
    RAIN_FOG("rain_fog", "雾笺雨窗", "重力雨滴 · 霓虹雾窗", "FX"),
    HANABI("hanabi", "花火词幕", "日系词幕 · 鼓点烟花", "PV"),
    CLOCKWORK("clockwork", "时计齿轮", "啮合表盘 · 鼓面脉冲", "MECH"),
    TYPOGRAPHY("typography", "浮名巨幕", "超大排版 · 电影海报", "MG"),
    BLACKHOLE("blackhole", "黑洞视界", "AGSL引力透镜吸积盘", "NEW");

    companion object {
        fun fromKey(k: String): StageMode = entries.firstOrNull { it.key == k } ?: VINYL
    }
}

/**
 * Shared live lyric tracker for all PV director stages.
 * Only triggers recomposition when the active lyric line index actually changes.
 */
@Composable
private fun rememberActiveLyricIndex(lyrics: Lyrics, position: () -> Long, offsetMs: Long): Int {
    var activeIdx by remember(lyrics) { mutableIntStateOf(0) }
    val posGetter by rememberUpdatedState(position)
    val off by rememberUpdatedState(offsetMs)

    LaunchedEffect(lyrics) {
        while (true) withFrameNanos {
            val p = (posGetter() + off).coerceAtLeast(0L)
            val idx = lyrics.lines.indexOfLast { it.startMs <= p + 120 }.coerceAtLeast(0)
            if (idx != activeIdx) activeIdx = idx
        }
    }
    return activeIdx
}

/** Shared word-by-word glowing swept lyric text component; reads position in draw phase (zero recomposition). */
@Composable
private fun KaraokeSweptText(
    line: LyricLine,
    position: () -> Long,
    frame: () -> Long,
    accent: Color,
    fontSize: Int,
    textAlign: TextAlign = TextAlign.Center,
    fontWeight: FontWeight = FontWeight.Black,
    fontStyle: FontStyle = FontStyle.Normal,
    letterSpacing: Float = 0f,
    modifier: Modifier = Modifier,
) {
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = line.text,
        onTextLayout = { layout = it },
        textAlign = textAlign,
        style = TextStyle(
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.28f).sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            letterSpacing = letterSpacing.sp,
            color = Color.White,
            shadow = Shadow(accent.copy(alpha = 0.78f), Offset.Zero, 34f),
        ),
        modifier = modifier.drawWithContent {
            val l = layout
            if (l == null) {
                drawContent(); return@drawWithContent
            }
            frame()
            val chars = sungChars(line, position())
            val bounds = Rect(Offset.Zero, size)
            drawIntoCanvas { c ->
                c.saveLayer(bounds, Paint().apply { alpha = 0.28f }); drawContent(); c.restore()
                c.saveLayer(bounds, Paint())
                drawContent()
                val fade = 26.dp.toPx()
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
}

@Composable
private fun ChronographTimeLabel(
    position: () -> Long,
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    var sec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            val next = posGetter().coerceAtLeast(0L) / 1000L
            if (next != sec) sec = next
            delay(250)
        }
    }
    Text(
        text = "CHRONOGRAPH · ${formatMs(sec * 1000L)}",
        color = Color(0xFFFFD88A).copy(alpha = 0.78f),
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.8.sp,
        modifier = modifier,
    )
}

@Composable
private fun EmptyLyricPlaceholder(song: Song, label: String, accent: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 32.dp),
    ) {
        Text(song.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(song.artistText, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 1: 绘光舞台 (BEAMS) — Volumetric Stage Spotlights & Atmospheric Haze Tracking Lyrics
// ═══════════════════════════════════════════════════════════════════════════════════════════
@Composable
fun BeamsLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    onSeek: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)
    val prevLine = lyrics.lines.getOrNull(idx - 1)
    val nextLine = lyrics.lines.getOrNull(idx + 1)

    val smoothTargetX = remember { floatArrayOf(-1f) }
    val lastBeamNanos = remember { longArrayOf(0L) }

    Box(modifier.fillMaxSize()) {
        // Full-bleed volumetric stage spotlight cones + dust motes
        Canvas(Modifier.fillMaxSize()) {
            val now = spectrum.frame
            val prevNanos = lastBeamNanos[0]
            val dt = if (prevNanos == 0L) 0.016f else ((now - prevNanos) / 1e9f).coerceIn(0f, 0.05f)
            lastBeamNanos[0] = now

            val t = spectrum.elapsedSec
            val topSafePx = contentPadding.calculateTopPadding().toPx()
            val bottomSafePx = contentPadding.calculateBottomPadding().toPx()
            val lampY = topSafePx + 10.dp.toPx()
            val endY = size.height * 0.96f
            val wordRatio = curLine?.let { lineProgress(it, adjustedPos()) } ?: 0.5f
            val vocal = (spectrum.vocal * spectrum.drive).coerceIn(0f, 1.6f)
            val kick = (spectrum.kickPulse * spectrum.drive).coerceIn(0f, 1.3f)
            val chorus = spectrum.chorusEnergy
            val rawTargetX = size.width * (0.20f + wordRatio * 0.60f) + tilt.x * 38f
            val targetX = if (smoothTargetX[0] < 0f) {
                rawTargetX
            } else {
                smoothTargetX[0] + (rawTargetX - smoothTargetX[0]) * (1f - kotlin.math.exp(-5.5f * dt))
            }
            smoothTargetX[0] = targetX
            val targetY = topSafePx + (size.height - topSafePx - bottomSafePx).coerceAtLeast(1f) * 0.50f

            // 3 album-art-driven volumetric spotlight trusses anchored right at the lamp lens center
            val rightBeamColor = lerp(artColors.tertiary, artColors.accent, 0.50f)
            val rig = listOf(
                Triple(size.width * 0.16f, artColors.primary, 0.26f),
                Triple(size.width * 0.50f, artColors.accent, 0.36f),
                Triple(size.width * 0.84f, rightBeamColor, 0.26f),
            )
            val neck = 4.dp.toPx()
            rig.forEachIndexed { i, (originX, col, baseAlpha) ->
                val sway = sin(t * (0.45f + i * 0.14f) + i * 1.6f) * size.width * 0.14f
                val aimX = if (i == 1) targetX else targetX * 0.55f + (originX + sway) * 0.45f
                val spread = size.width * (0.17f + vocal * 0.065f + chorus * 0.06f)
                val dx = aimX - originX
                val dy = (endY - lampY).coerceAtLeast(1f)
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                // Unit vector perpendicular to beam axis so the narrow emitter neck stays centered on the lamp
                val nx = -dy / len
                val ny = dx / len
                val beamPath = Path().apply {
                    moveTo(originX - nx * neck, lampY - ny * neck)
                    lineTo(originX + nx * neck, lampY + ny * neck)
                    lineTo(aimX + spread, endY)
                    lineTo(aimX - spread, endY)
                    close()
                }
                val alpha = (baseAlpha + vocal * 0.18f + kick * 0.10f + chorus * 0.16f).coerceAtMost(0.72f)
                drawPath(
                    path = beamPath,
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = alpha * 0.85f),
                        0.22f to col.copy(alpha = alpha * 0.65f),
                        0.68f to col.copy(alpha = alpha * 0.22f),
                        1.0f to Color.Transparent,
                        startY = lampY,
                        endY = endY,
                    ),
                    blendMode = BlendMode.Plus,
                )
                // Bright lamp lens flare centered exactly at the beam origin
                val flareR = 46f + kick * 18f + vocal * 8f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.90f), col.copy(alpha = 0.45f), Color.Transparent),
                        center = Offset(originX, lampY),
                        radius = flareR,
                    ),
                    radius = flareR,
                    center = Offset(originX, lampY),
                    blendMode = BlendMode.Plus,
                )
            }

            // Illuminated stage halo exactly behind the sung word
            val spotRadius = size.width * (0.36f + vocal * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(artColors.accent.copy(alpha = 0.28f + vocal * 0.18f), Color.Transparent),
                    center = Offset(targetX, targetY),
                    radius = spotRadius,
                ),
                radius = spotRadius,
                center = Offset(targetX, targetY),
                blendMode = BlendMode.Plus,
            )

            // Floating illuminated stage dust motes
            for (m in 0 until 34) {
                val mx = ((m * 137.5f + t * (12f + (m % 5) * 6f)) % size.width)
                val my = ((m * 89.3f - t * (8f + (m % 4) * 5f)) % size.height + size.height) % size.height
                val distBeam = abs(mx - targetX) / (size.width * 0.42f)
                val lit = (1f - distBeam).coerceIn(0.08f, 1f) * (0.4f + spectrum.treble * 0.8f)
                drawCircle(
                    Color.White.copy(alpha = lit * 0.65f),
                    radius = 1.4f + (m % 3) * 1.1f,
                    center = Offset(mx, my),
                    blendMode = BlendMode.Plus,
                )
            }
        }

        // Lit Lyrics Centerpiece framed within safe chrome insets
        Box(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (curLine == null) {
                EmptyLyricPlaceholder(song, "舞台聚光已就绪 · 纯音乐", artColors.accent)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (prevLine != null) {
                        Text(
                            text = prevLine.text,
                            color = Color.White.copy(alpha = 0.26f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clickable { onSeek((prevLine.startMs - offsetMs).coerceAtLeast(0L)) }
                                .padding(bottom = 18.dp),
                        )
                    }

                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = {
                            (fadeIn(tween(320)) + slideInVertically { it / 4 }) togetherWith
                                (fadeOut(tween(240)) + slideOutVertically { -it / 4 })
                        },
                        label = "beams_line",
                    ) { targetIdx ->
                        val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = artColors.accent,
                                fontSize = 31,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ln.secondaryLines(subMode).forEach { sub ->
                                Text(
                                    text = sub,
                                    color = Color.White.copy(alpha = 0.76f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }

                    if (nextLine != null) {
                        Text(
                            text = nextLine.text,
                            color = Color.White.copy(alpha = 0.34f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clickable { onSeek((nextLine.startMs - offsetMs).coerceAtLeast(0L)) }
                                .padding(top = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 2: 雾笺雨窗 (RAIN_FOG) — Gyro-Gravity Raindrops on Seamless Neon Night Window
// ═══════════════════════════════════════════════════════════════════════════════════════════
private class RainSimulation(private val count: Int = 68) {
    val x = FloatArray(count) { Random.nextFloat() }
    val y = FloatArray(count) { Random.nextFloat() }
    val r = FloatArray(count) { 2.5f + Random.nextFloat() * 7.5f }
    val vy = FloatArray(count) { 0.03f + Random.nextFloat() * 0.14f }
    val trailLen = FloatArray(count) { 0.02f + Random.nextFloat() * 0.09f }
    val wobble = FloatArray(count) { Random.nextFloat() * 6.28f }
    private var lastNanos = 0L

    fun step(now: Long, tiltX: Float, vocal: Float, kick: Float, chorus: Float) {
        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = now
        val speedBoost = 1f + vocal * 1.1f + chorus * 0.7f
        for (i in 0 until count) {
            val slide = (vy[i] * speedBoost + if (r[i] > 6.5f) kick * 0.16f else 0f)
            y[i] += slide * dt
            x[i] += (tiltX * 0.14f + sin(y[i] * 18f + wobble[i]) * 0.008f) * dt
            if (y[i] > 1.12f) {
                y[i] = -0.05f
                x[i] = Random.nextFloat()
                r[i] = 2.5f + Random.nextFloat() * 7.5f
            }
            if (x[i] < -0.05f) x[i] = 1.05f
            if (x[i] > 1.05f) x[i] = -0.05f
        }
    }
}

@Composable
fun RainFogLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)
    val nextLine = lyrics.lines.getOrNull(idx + 1)
    val sim = remember { RainSimulation(72) }

    Box(modifier.fillMaxSize()) {
        // Seamless full-bleed city bokeh lights + gyro-gravity raindrops (no mid-screen white box seam)
        Canvas(Modifier.fillMaxSize()) {
            val now = spectrum.frame
            sim.step(now, tilt.x, spectrum.vocal * spectrum.drive, spectrum.kickPulse * spectrum.drive, spectrum.chorusEnergy)

            // Distant out-of-focus neon city traffic bokeh
            val bokehColors = listOf(artColors.accent, artColors.primary, Color(0xFFFFB74D), Color(0xFF4DEEEA))
            for (b in 0 until 14) {
                val bx = ((b * 0.193f + tilt.x * 0.06f + sin(spectrum.elapsedSec * 0.15f + b) * 0.03f + 2f) % 1f) * size.width
                val by = ((b * 0.271f + tilt.y * 0.05f + 2f) % 1f) * size.height
                val rad = size.minDimension * (0.07f + (b % 4) * 0.035f) * (1f + spectrum.vocal * 0.18f)
                val col = bokehColors[b % bokehColors.size]
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(col.copy(alpha = 0.22f), col.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(bx, by),
                        radius = rad,
                    ),
                    radius = rad,
                    center = Offset(bx, by),
                    blendMode = BlendMode.Screen,
                )
            }

            // Physics raindrops & condensation trails sliding under phone tilt gravity
            for (i in sim.x.indices) {
                val px = sim.x[i] * size.width
                val py = sim.y[i] * size.height
                val rad = sim.r[i]
                val tLen = sim.trailLen[i] * size.height
                // Wipe trail behind larger falling drops
                if (rad > 5f) {
                    drawLine(
                        brush = Brush.verticalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.16f)),
                            startY = py - tLen,
                            endY = py,
                        ),
                        start = Offset(px - tilt.x * 16f, py - tLen),
                        end = Offset(px, py),
                        strokeWidth = rad * 0.7f,
                        cap = StrokeCap.Round,
                    )
                }
                // Drop shadow & refracted bright rim + highlight bead
                drawCircle(Color.Black.copy(alpha = 0.25f), radius = rad * 1.15f, center = Offset(px + 1.5f, py + 2.5f))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(artColors.accent.copy(alpha = 0.25f), Color.White.copy(alpha = 0.35f)),
                        center = Offset(px, py + rad * 0.3f),
                        radius = rad,
                    ),
                    radius = rad,
                    center = Offset(px, py),
                )
                drawCircle(
                    Color.White.copy(alpha = 0.85f),
                    radius = rad * 0.32f,
                    center = Offset(px - rad * 0.28f, py - rad * 0.28f),
                )
            }
        }

        // Rainy-window lyric centerpiece framed within safe chrome insets
        Box(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (curLine == null) {
                EmptyLyricPlaceholder(song, "夜雨凝雾 · 倾斜手机可改变雨滴流向", artColors.accent)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "RAINY WINDOW · 倾斜手机牵引雨珠",
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 10.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 22.dp),
                    )
                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(350)) },
                        label = "rain_line",
                    ) { targetIdx ->
                        val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = Color(0xFF9BE7FF),
                                fontSize = 30,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ln.secondaryLines(subMode).forEach { sub ->
                                Text(
                                    text = sub,
                                    color = Color(0xFFD8F3FF).copy(alpha = 0.78f),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    if (nextLine != null) {
                        Text(
                            text = nextLine.text,
                            color = Color.White.copy(alpha = 0.30f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 3: 花火词幕 (HANABI) — Japanese Lyric-PV with Rising Fireworks & Kick-Triggered Blooms
// ═══════════════════════════════════════════════════════════════════════════════════════════
private class HanabiEngine {
    private val cap = 320
    private val x = FloatArray(cap); private val y = FloatArray(cap)
    private val vx = FloatArray(cap); private val vy = FloatArray(cap)
    private val life = FloatArray(cap); private val pSize = FloatArray(cap)
    private val colorIdx = IntArray(cap)
    private var next = 0
    private var lastNanos = 0L
    private var lastKickSeq = -1L

    fun launchBurst(cx: Float, cy: Float, count: Int, speedScale: Float, paletteIdx: Int) {
        repeat(count) {
            val i = next; next = (next + 1) % cap
            val ang = (it.toFloat() / count) * 2f * PI.toFloat() + Random.nextFloat() * 0.14f
            val spd = (0.14f + Random.nextFloat() * 0.42f) * speedScale
            x[i] = cx; y[i] = cy
            vx[i] = cos(ang) * spd; vy[i] = sin(ang) * spd - 0.08f
            life[i] = 1f
            pSize[i] = 2f + Random.nextFloat() * 3.8f
            colorIdx[i] = paletteIdx
        }
    }

    fun stepAndDraw(scope: DrawScope, spectrum: SpectrumState, palette: List<Color>) = with(scope) {
        val now = spectrum.frame
        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = now

        if (spectrum.kickSequence != lastKickSeq) {
            lastKickSeq = spectrum.kickSequence
            val bursts = if (spectrum.chorusEnergy > 0.4f) 2 else 1
            repeat(bursts) {
                launchBurst(
                    cx = 0.16f + Random.nextFloat() * 0.68f,
                    cy = 0.16f + Random.nextFloat() * 0.56f,
                    count = (28 * spectrum.drive).toInt().coerceIn(14, 52),
                    speedScale = 0.85f + spectrum.bass * 0.6f,
                    paletteIdx = Random.nextInt(palette.size),
                )
            }
        }

        // Occasional ambient chrysanthemum even on soft passages (frame-rate-independent)
        if (Random.nextFloat() < 1.35f * dt * spectrum.drive) {
            launchBurst(
                cx = 0.15f + Random.nextFloat() * 0.7f,
                cy = 0.15f + Random.nextFloat() * 0.5f,
                count = 20,
                speedScale = 0.75f,
                paletteIdx = Random.nextInt(palette.size),
            )
        }

        val drag = kotlin.math.exp(-2.1f * dt)
        for (i in 0 until cap) {
            if (life[i] <= 0f) continue
            val prevX = x[i] * size.width
            val prevY = y[i] * size.height
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            vy[i] += 0.24f * dt // gravity arc
            vx[i] *= drag
            vy[i] *= drag
            life[i] -= dt * 0.72f
            val l = life[i].coerceAtLeast(0f)
            val cx = x[i] * size.width
            val cy = y[i] * size.height
            val col = palette[colorIdx[i] % palette.size]
            // Trailing spark tail
            drawLine(
                color = col.copy(alpha = l * 0.75f),
                start = Offset(prevX, prevY),
                end = Offset(cx, cy),
                strokeWidth = pSize[i] * l * 0.9f,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus,
            )
            // Luminous chrysanthemum ember tip
            drawCircle(col.copy(alpha = l * 0.32f), radius = pSize[i] * 2.8f * l, center = Offset(cx, cy), blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = l * 0.95f), radius = pSize[i] * 0.55f * l, center = Offset(cx, cy))
        }
        // Subtle rising MG geometric diamonds near corners
        val t = spectrum.elapsedSec
        for (k in 0 until 6) {
            val rx = size.width * ((k * 0.19f + 0.08f) % 1f)
            val ry = size.height * (1f - ((t * 0.12f + k * 0.21f) % 1f))
            val s = 8f + (k % 3) * 5f + spectrum.treble * 8f
            rotate(45f + t * 25f * (if (k % 2 == 0) 1 else -1), Offset(rx, ry)) {
                drawRect(
                    color = palette[k % palette.size].copy(alpha = 0.28f),
                    topLeft = Offset(rx - s / 2f, ry - s / 2f),
                    size = Size(s, s),
                    style = Stroke(2f),
                )
            }
        }
    }
}

@Composable
fun HanabiLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)
    val engine = remember { HanabiEngine() }
    val palette = remember(artColors) {
        listOf(artColors.accent, Color(0xFFFFD166), Color(0xFF4DFFEA), Color(0xFFFF6B9D), artColors.primary)
    }

    // Pop an extra firework bloom whenever a new lyric line enters!
    LaunchedEffect(idx) {
        engine.launchBurst(
            cx = 0.22f + (idx % 3) * 0.28f,
            cy = 0.24f + ((idx * 7) % 3) * 0.16f,
            count = 32,
            speedScale = 0.95f,
            paletteIdx = idx % palette.size,
        )
    }

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            engine.stepAndDraw(this, spectrum, palette)
        }

        Box(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (curLine == null) {
                EmptyLyricPlaceholder(song, "花火绽放 · 随鼓点升空", artColors.accent)
            } else {
                AnimatedContent(
                    targetState = idx,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.78f, animationSpec = spring(0.55f, Spring.StiffnessMediumLow)) + fadeIn(tween(220))) togetherWith
                            (scaleOut(targetScale = 1.12f, animationSpec = tween(220)) + fadeOut(tween(180)))
                    },
                    label = "hanabi_card",
                ) { targetIdx ->
                    val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                    val blockCol = palette[targetIdx % palette.size]
                    val tiltDeg = if (targetIdx % 2 == 0) -2.2f else 2.2f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .graphicsLayer {
                                spectrum.frame
                                rotationZ = tiltDeg
                                val pop = 1f + spectrum.kickPulse * 0.028f * spectrum.drive.coerceAtMost(1.35f)
                                scaleX = pop; scaleY = pop
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Punchy Japanese PV tag ribbon
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(blockCol)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "✦ SCENE %02d".format(targetIdx + 1),
                                color = Color(0xFF0A0812),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.6.sp,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        // Crisp kinetic color-bordered lyric block
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0x8A0D0A18))
                                .border(2.dp, blockCol.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 22.dp, vertical = 18.dp),
                        ) {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = blockCol,
                                fontSize = 29,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        ln.secondaryLines(subMode).forEach { sub ->
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = sub,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.42f))
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 4: 时计齿轮 (CLOCKWORK) — Mechanical Interlocking Gears, Pendulum & Drumhead Pulse
// ═══════════════════════════════════════════════════════════════════════════════════════════
private fun DrawScope.drawMechanicalGear(
    center: Offset,
    outerR: Float,
    innerR: Float,
    teeth: Int,
    angleDeg: Float,
    color: Color,
    strokeWidth: Float = 2.2f,
) {
    val path = Path()
    val step = (2.0 * PI) / teeth
    val startRad = Math.toRadians(angleDeg.toDouble())
    for (i in 0 until teeth) {
        val a0 = startRad + i * step
        val a1 = a0 + step * 0.22
        val a2 = a0 + step * 0.34
        val a3 = a0 + step * 0.66
        val a4 = a0 + step * 0.78
        val pts = listOf(
            Offset(center.x + (cos(a0) * innerR).toFloat(), center.y + (sin(a0) * innerR).toFloat()),
            Offset(center.x + (cos(a1) * innerR).toFloat(), center.y + (sin(a1) * innerR).toFloat()),
            Offset(center.x + (cos(a2) * outerR).toFloat(), center.y + (sin(a2) * outerR).toFloat()),
            Offset(center.x + (cos(a3) * outerR).toFloat(), center.y + (sin(a3) * outerR).toFloat()),
            Offset(center.x + (cos(a4) * innerR).toFloat(), center.y + (sin(a4) * innerR).toFloat()),
        )
        if (i == 0) path.moveTo(pts[0].x, pts[0].y) else path.lineTo(pts[0].x, pts[0].y)
        for (p in 1 until pts.size) path.lineTo(pts[p].x, pts[p].y)
    }
    path.close()
    drawPath(path, color.copy(alpha = 0.08f))
    drawPath(path, color, style = Stroke(strokeWidth))
    // Inner mechanical spokes
    val hub = innerR * 0.42f
    drawCircle(color.copy(alpha = 0.85f), radius = innerR * 0.82f, center = center, style = Stroke(strokeWidth * 0.8f))
    drawCircle(color, radius = hub, center = center, style = Stroke(strokeWidth))
    for (s in 0 until 6) {
        val sa = startRad + s * PI / 3.0
        drawLine(
            color = color.copy(alpha = 0.65f),
            start = Offset(center.x + (cos(sa) * hub).toFloat(), center.y + (sin(sa) * hub).toFloat()),
            end = Offset(center.x + (cos(sa) * innerR * 0.82f).toFloat(), center.y + (sin(sa) * innerR * 0.82f).toFloat()),
            strokeWidth = strokeWidth,
        )
    }
}

@Composable
fun ClockworkLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)
    val prevLine = lyrics.lines.getOrNull(idx - 1)
    val nextLine = lyrics.lines.getOrNull(idx + 1)

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            spectrum.frame
            val t = spectrum.elapsedSec
            val topPx = contentPadding.calculateTopPadding().toPx()
            val bottomPx = contentPadding.calculateBottomPadding().toPx()
            val stageCenterY = topPx + (size.height - topPx - bottomPx).coerceAtLeast(1f) * 0.50f
            val kick = (spectrum.kickPulse * spectrum.drive).coerceIn(0f, 1.3f)
            val mainCenter = Offset(size.width * 0.08f, stageCenterY)
            val bigR = size.minDimension * (0.48f + spectrum.bass * 0.008f)

            // Astrolabe outer degree tick dial
            drawCircle(artColors.accent.copy(alpha = 0.22f), radius = bigR * 1.18f, center = mainCenter, style = Stroke(1.5f))
            for (d in 0 until 60) {
                val a = Math.toRadians((d * 6.0) + t * 4.0)
                val major = d % 5 == 0
                val r0 = bigR * (if (major) 1.08f else 1.13f)
                val r1 = bigR * 1.18f
                drawLine(
                    color = if (major) artColors.accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.25f),
                    start = Offset(mainCenter.x + (cos(a) * r0).toFloat(), mainCenter.y + (sin(a) * r0).toFloat()),
                    end = Offset(mainCenter.x + (cos(a) * r1).toFloat(), mainCenter.y + (sin(a) * r1).toFloat()),
                    strokeWidth = if (major) 2.5f else 1.2f,
                )
            }

            // Interlocking Gear 1 (Main Brass/Accent Wheel)
            drawMechanicalGear(
                center = mainCenter,
                outerR = bigR,
                innerR = bigR * 0.89f,
                teeth = 24,
                angleDeg = t * 14f,
                color = artColors.accent.copy(alpha = 0.62f),
                strokeWidth = 2.4f,
            )
            // Interlocking Gear 2 (Counter-rotating upper satellite)
            val g2R = bigR * 0.44f
            drawMechanicalGear(
                center = Offset(mainCenter.x + bigR * 0.96f, mainCenter.y - bigR * 0.98f),
                outerR = g2R,
                innerR = g2R * 0.84f,
                teeth = 12,
                angleDeg = -t * 28f + 15f,
                color = Color(0xFFFFD88A).copy(alpha = 0.50f),
                strokeWidth = 2f,
            )
            // Interlocking Gear 3 (Counter-rotating lower satellite)
            val g3R = bigR * 0.36f
            drawMechanicalGear(
                center = Offset(mainCenter.x + bigR * 0.90f, mainCenter.y + bigR * 0.96f),
                outerR = g3R,
                innerR = g3R * 0.82f,
                teeth = 10,
                angleDeg = -t * 33.6f,
                color = artColors.primary.copy(alpha = 0.65f),
                strokeWidth = 2f,
            )

            // Escapement Pendulum sweeping at top-right
            val pivot = Offset(size.width * 0.82f, topPx + 12.dp.toPx())
            val swing = sin(t * 2.2f) * 20f
            rotate(swing, pivot) {
                val bob = Offset(pivot.x, pivot.y + size.height * 0.16f)
                drawLine(Color.White.copy(alpha = 0.35f), pivot, bob, strokeWidth = 2f)
                drawCircle(artColors.accent.copy(alpha = 0.32f + kick * 0.34f), radius = 22f + kick * 9f, center = bob, blendMode = BlendMode.Plus)
                drawCircle(Color(0xFFFFE5A8), radius = 11f, center = bob, style = Stroke(2.2f))
            }

            // Smooth monotonic outward drumhead pulse ring around gear core on kick hits
            if (spectrum.kickWaveAlpha > 0.01f) {
                drawCircle(
                    color = artColors.accent.copy(alpha = (spectrum.kickWaveAlpha * 0.52f * spectrum.drive).coerceIn(0f, 0.55f)),
                    radius = bigR * (0.48f + spectrum.kickWave * 0.98f),
                    center = mainCenter,
                    style = Stroke(2.8f),
                    blendMode = BlendMode.Plus,
                )
            }
        }

        // Right-aligned orbital lyric column framed within safe chrome insets
        Box(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (curLine == null) {
                EmptyLyricPlaceholder(song, "时计齿轮 · 随律动啮合运转", artColors.accent)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 52.dp, end = 24.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    ChronographTimeLabel(
                        position = adjustedPos,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    if (prevLine != null) {
                        Text(
                            text = prevLine.text,
                            color = Color.White.copy(alpha = 0.26f),
                            fontSize = 15.sp,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 14.dp),
                        )
                    }
                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = {
                            (fadeIn(tween(280)) + slideInVertically { it / 3 }) togetherWith
                                (fadeOut(tween(200)) + slideOutVertically { -it / 3 })
                        },
                        label = "clockwork_line",
                    ) { targetIdx ->
                        val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                        Column(horizontalAlignment = Alignment.End) {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = Color(0xFFFFD88A),
                                fontSize = 29,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ln.secondaryLines(subMode).forEach { sub ->
                                Text(
                                    text = sub,
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    if (nextLine != null) {
                        Text(
                            text = nextLine.text,
                            color = Color.White.copy(alpha = 0.34f),
                            fontSize = 15.sp,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 5: 浮名巨幕 (TYPOGRAPHY) — Kinetic Editorial Poster / Tilt Perspective Motion Graphics
// ═══════════════════════════════════════════════════════════════════════════════════════════
/** Adaptive watermark font size so editorial poster background typography never clips off-screen. */
internal fun typographyWatermarkSizeSp(textLength: Int): Int = when {
    textLength <= 6 -> 60
    textLength <= 14 -> 46
    textLength <= 24 -> 36
    else -> 28
}

@Composable
fun TypographyLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    inChorus: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)
    val nextLine = lyrics.lines.getOrNull(idx + 1)

    Box(modifier.fillMaxSize()) {
        // Editorial Swiss/Japanese Poster Frame + Corner Registration Marks + Live Accent Slash
        Canvas(Modifier.fillMaxSize()) {
            spectrum.frame
            val topPx = contentPadding.calculateTopPadding().toPx()
            val bottomPx = contentPadding.calculateBottomPadding().toPx()
            val pad = 18.dp.toPx()
            val cLen = 18.dp.toPx()
            val frameTop = topPx + pad
            val frameBottom = (size.height - bottomPx - pad).coerceAtLeast(frameTop + 100f)
            val rimCol = Color.White.copy(alpha = 0.28f + spectrum.kickPulse * 0.35f)
            // 4 corner registration crosshairs framing the safe stage area
            val corners = listOf(
                Offset(pad, frameTop) to Pair(Offset(1f, 0f), Offset(0f, 1f)),
                Offset(size.width - pad, frameTop) to Pair(Offset(-1f, 0f), Offset(0f, 1f)),
                Offset(pad, frameBottom) to Pair(Offset(1f, 0f), Offset(0f, -1f)),
                Offset(size.width - pad, frameBottom) to Pair(Offset(-1f, 0f), Offset(0f, -1f)),
            )
            corners.forEach { (pt, dirs) ->
                drawLine(rimCol, pt, Offset(pt.x + dirs.first.x * cLen, pt.y + dirs.first.y * cLen), 2f)
                drawLine(rimCol, pt, Offset(pt.x + dirs.second.x * cLen, pt.y + dirs.second.y * cLen), 2f)
            }
            // Diagonal editorial color accent slash reacting to bass
            val midY = (frameTop + frameBottom) * 0.5f
            val slashY = midY + (frameBottom - frameTop) * (0.06f + sin(spectrum.elapsedSec * 0.5f) * 0.04f)
            drawLine(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, artColors.accent.copy(alpha = 0.65f), Color.Transparent)),
                start = Offset(0f, slashY - 26f),
                end = Offset(size.width, slashY + 26f),
                strokeWidth = 3f + spectrum.bass * 6f,
                blendMode = BlendMode.Plus,
            )
        }

        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            // Adaptive-size background watermark text — fits cleanly inside poster bounds without clipping!
            if (curLine != null) {
                val wmSize = typographyWatermarkSizeSp(curLine.text.length)
                Text(
                    text = curLine.text.uppercase(),
                    color = artColors.accent,
                    fontSize = wmSize.sp,
                    lineHeight = (wmSize * 1.18f).sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = true,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                        .graphicsLayer {
                            spectrum.frame
                            alpha = (0.13f + spectrum.vocal * 0.08f).coerceIn(0f, 1f)
                            rotationZ = -4f + tilt.x * 2.5f
                            rotationY = tilt.x * 10f
                            scaleX = 1.0f + spectrum.bass * 0.04f
                            scaleY = 1.0f + spectrum.bass * 0.04f
                            cameraDistance = 12f * density
                        },
                )
            }

            // Top-Left & Top-Right Editorial Metadata Stamps
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "NO.%03d // ${song.artistText.uppercase()}".format(idx + 1),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (inChorus) "★ CLIMAX" else "KINETIC MG",
                    color = artColors.accent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                )
            }

            // Foreground Kinetic Active Line + Tilted Next Line
            if (curLine == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyLyricPlaceholder(song, "浮名巨幕 · 电影级动态排版", artColors.accent)
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                        .graphicsLayer {
                            rotationY = tilt.x * 10f
                            rotationX = -tilt.y * 8f
                            cameraDistance = 14f * density
                        },
                ) {
                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith
                                (fadeOut(tween(180)) + slideOutVertically { -it / 2 })
                        },
                        label = "typo_line",
                    ) { targetIdx ->
                        val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                        Column {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = artColors.accent,
                                fontSize = 34,
                                textAlign = TextAlign.Start,
                                letterSpacing = -0.5f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ln.secondaryLines(subMode).forEach { sub ->
                                Text(
                                    text = sub,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        }
                    }

                    if (nextLine != null) {
                        Spacer(Modifier.height(24.dp))
                        Text(
                            text = "NEXT → ${nextLine.text}",
                            color = Color.White.copy(alpha = 0.38f),
                            fontSize = 14.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { rotationZ = -2.5f },
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════════════
// STAGE 6: 黑洞视界 (BLACKHOLE) — AGSL Relativistic Accretion Singularity
// ═══════════════════════════════════════════════════════════════════════════════════════════
private const val BLACKHOLE_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float iBass;
uniform float iVocal;
uniform float iTreble;
uniform float iChorus;
uniform float2 iTilt;
uniform float iCenterY;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
float noise(float2 p) {
    float2 i = floor(p); float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(iResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = (uv - float2(0.5, iCenterY)) * float2(aspect, 1.0) - iTilt * 0.08;
    float r = length(p);
    float ang = atan(p.y, p.x);

    // Event horizon radius pulses subtly on kick bass
    float rs = 0.145 + iBass * 0.018;
    // Relativistic gravitational lensing swirl
    float spin = iTime * (1.25 + iChorus * 0.65) + 0.55 / max(r, 0.06);
    float2 tilted = float2(p.x, p.y * (2.6 + iTilt.y * 0.6));
    float diskR = length(tilted);

    // Superheated plasma accretion disk bands
    float spiral = noise(float2(ang * 3.0 + spin * 1.4, diskR * 12.0 - iTime * 1.6));
    float spiral2 = noise(float2(ang * 6.0 - spin * 2.1, r * 18.0));
    float disk = exp(-abs(diskR - rs * 2.05) * (9.5 - iVocal * 2.5)) * (0.65 + 0.75 * spiral);

    // Gravitational lensed photon ring (Einstein ring wrapping above & below horizon!)
    float photonRing = exp(-abs(r - rs * 1.18) * 34.0) * (1.1 + iTreble * 0.9 + iChorus * 0.6);
    float halo = exp(-max(r - rs, 0.0) * 4.8) * (0.45 + 0.55 * spiral2);

    // Relativistic Doppler beaming (brighter on approaching left side)
    float doppler = 0.72 + 0.42 * cos(ang + 0.6);

    float3 hot = mix(c0, c2, clamp(spiral + iVocal * 0.35, 0.0, 1.0));
    float3 plasma = mix(c1, float3(1.0, 0.96, 0.92), clamp(photonRing * 0.85, 0.0, 1.0));
    float3 col = (hot * disk * 1.65 + plasma * photonRing * 1.8 + c0 * halo * 0.55) * doppler;

    // Pitch-black singularity shadow inside event horizon
    float shadow = smoothstep(rs * 0.94, rs * 1.06, r);
    col *= shadow;

    float3 clamped = clamp(col, 0.0, 1.0);
    float maxChan = max(clamped.r, max(clamped.g, clamped.b));
    float alpha = clamp(max(maxChan, length(clamped) * 1.15) + (1.0 - shadow) * 0.96, 0.0, 1.0);
    return half4(half3(min(clamped, float3(alpha))), half(alpha));
}
"""

@Composable
fun BlackholeLyricStage(
    song: Song,
    lyrics: Lyrics,
    position: () -> Long,
    offsetMs: Long,
    subMode: Int,
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    inChorus: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val posGetter by rememberUpdatedState(position)
    val curOffset by rememberUpdatedState(offsetMs)
    val adjustedPos: () -> Long = remember { { (posGetter() + curOffset).coerceAtLeast(0L) } }
    val idx = rememberActiveLyricIndex(lyrics, position, offsetMs)
    val curLine = lyrics.lines.getOrNull(idx)

    Box(modifier.fillMaxSize()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            BlackholeAgslLayer(artColors, spectrum, tilt, contentPadding)
        } else {
            BlackholeCanvasFallback(artColors, spectrum, contentPadding)
        }

        // Orbiting relativistic sparks spiralling into the singularity
        Canvas(Modifier.fillMaxSize()) {
            spectrum.frame
            val topPx = contentPadding.calculateTopPadding().toPx()
            val bottomPx = contentPadding.calculateBottomPadding().toPx()
            val centerY = topPx + (size.height - topPx - bottomPx).coerceAtLeast(1f) * 0.5f
            val t = spectrum.elapsedSec
            val minD = size.minDimension
            for (i in 0 until 40) {
                val phase = (t * (0.28f + (i % 5) * 0.06f) + i * 0.17f) % 1f
                val rad = minD * (0.48f * (1f - phase) + 0.14f)
                val ang = phase * 9.5f + i * 1.618f
                val px = center.x + cos(ang) * rad
                val py = centerY + sin(ang) * rad * 0.44f
                val a = sin(phase * PI.toFloat()) * (0.55f + spectrum.treble * 0.45f)
                drawCircle(
                    color = lerp(artColors.accent, Color.White, phase).copy(alpha = a.coerceIn(0f, 1f)),
                    radius = 1.6f + (1f - phase) * 2.4f,
                    center = Offset(px, py),
                    blendMode = BlendMode.Plus,
                )
            }
        }

        // Event-horizon illuminated lyrics floating across the singularity
        Box(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (curLine == null) {
                EmptyLyricPlaceholder(song, "黑洞视界 · 引力透镜奇点共振", artColors.accent)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (inChorus) "EVENT HORIZON · SINGULARITY OVERDRIVE" else "GRAVITATIONAL LENSING · 奇点共振",
                        color = artColors.accent.copy(alpha = 0.80f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 18.dp),
                    )
                    AnimatedContent(
                        targetState = idx,
                        transitionSpec = {
                            (fadeIn(tween(340)) + scaleIn(initialScale = 0.90f)) togetherWith
                                (fadeOut(tween(240)) + scaleOut(targetScale = 1.08f))
                        },
                        label = "bh_line",
                    ) { targetIdx ->
                        val ln = lyrics.lines.getOrNull(targetIdx) ?: curLine
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            KaraokeSweptText(
                                line = ln,
                                position = adjustedPos,
                                frame = { spectrum.frame },
                                accent = artColors.accent,
                                fontSize = 30,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ln.secondaryLines(subMode).forEach { sub ->
                                Text(
                                    text = sub,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun BlackholeAgslLayer(
    artColors: ArtColors,
    spectrum: SpectrumState,
    tilt: TiltState,
    contentPadding: PaddingValues,
) {
    val shader = remember { runCatching { RuntimeShader(BLACKHOLE_SHADER) }.getOrNull() }
    if (shader == null) {
        BlackholeCanvasFallback(artColors, spectrum, contentPadding)
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    val scale = 2.5f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val topPx = with(density) { contentPadding.calculateTopPadding().toPx() }
        val bottomPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
        val centerYFrac = ((topPx + (fullH - topPx - bottomPx) * 0.5f) / fullH).coerceIn(0.32f, 0.68f)
        val w = (constraints.maxWidth / scale).coerceAtLeast(1f)
        val h = (constraints.maxHeight / scale).coerceAtLeast(1f)
        Canvas(
            Modifier
                .align(Alignment.TopStart)
                .requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() })
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale; scaleY = scale
                },
        ) {
            spectrum.frame
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", spectrum.elapsedSec)
            shader.setFloatUniform("iBass", (spectrum.bass * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iVocal", (spectrum.vocal * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iTreble", (spectrum.treble * spectrum.drive).coerceIn(0f, 2f))
            shader.setFloatUniform("iChorus", spectrum.chorusEnergy)
            shader.setFloatUniform("iTilt", tilt.x, tilt.y)
            shader.setFloatUniform("iCenterY", centerYFrac)
            shader.setFloatUniform("c0", artColors.primary.red, artColors.primary.green, artColors.primary.blue)
            shader.setFloatUniform("c1", artColors.secondary.red, artColors.secondary.green, artColors.secondary.blue)
            shader.setFloatUniform("c2", artColors.accent.red, artColors.accent.green, artColors.accent.blue)
            drawRect(brush)
        }
    }
}

@Composable
private fun BlackholeCanvasFallback(
    artColors: ArtColors,
    spectrum: SpectrumState,
    contentPadding: PaddingValues,
) {
    Canvas(Modifier.fillMaxSize()) {
        spectrum.frame
        val topPx = contentPadding.calculateTopPadding().toPx()
        val bottomPx = contentPadding.calculateBottomPadding().toPx()
        val c = Offset(center.x, topPx + (size.height - topPx - bottomPx).coerceAtLeast(1f) * 0.5f)
        val r = size.minDimension * (0.20f + spectrum.bass * 0.03f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(artColors.accent.copy(alpha = 0.65f), artColors.primary.copy(alpha = 0.35f), Color.Transparent),
                center = c,
                radius = r * 2.4f,
            ),
            radius = r * 2.4f,
            center = c,
            blendMode = BlendMode.Plus,
        )
        drawCircle(Color.Black, radius = r, center = c)
        drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 1.05f, center = c, style = Stroke(3f), blendMode = BlendMode.Plus)
    }
}
