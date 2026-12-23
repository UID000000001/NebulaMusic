package com.nebula.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.music.data.model.ChorusRange
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.glass
import kotlin.math.abs
import kotlin.math.sin

/**
 * Interactive aurora waveform scrubber with:
 *  - Live audio-reactive waveform bars
 *  - Official NetEase Chorus Climax golden/neon segment highlights
 *  - One-tap "✦ 跳转高潮 / 副歌高潮中" pill + streaming quality badge
 */
@Composable
fun WaveformSeekBar(
    position: () -> Long,
    durationMs: Long,
    chorusRanges: List<ChorusRange>,
    inChorus: Boolean,
    spectrum: SpectrumState,
    accent: Color,
    qualityLabel: String,
    onQualityClick: () -> Unit,
    onJumpChorus: (() -> Unit)?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var livePos by remember { mutableLongStateOf(0L) }
    var phase by remember { mutableFloatStateOf(0f) }
    val posProvider by rememberUpdatedState(position)

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else (now - last) / 1e9f
            last = now
            livePos = posProvider()
            phase += dt * 3.2f
        }
    }

    val safeDur = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (livePos.toFloat() / safeDur).coerceIn(0f, 1f)
    val displayPos = if (dragging) (dragFraction * safeDur).toLong() else livePos
    val chorusGold = Color(0xFFFFD166)

    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .pointerInput(safeDur) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek((f * safeDur).toLong())
                    }
                }
                .pointerInput(safeDur) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((dragFraction * safeDur).toLong())
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                spectrum.frame
                val bars = 56
                val gap = size.width / bars * 0.36f
                val barW = (size.width / bars) - gap
                val midY = size.height / 2f
                val playX = fraction * size.width

                // Subtle golden backdrop glow behind Chorus climax sections
                chorusRanges.forEach { range ->
                    val sX = (range.startMs.toFloat() / safeDur).coerceIn(0f, 1f) * size.width
                    val eX = (range.endMs.toFloat() / safeDur).coerceIn(0f, 1f) * size.width
                    if (eX > sX + 4f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                listOf(Color.Transparent, chorusGold.copy(alpha = if (inChorus) 0.24f else 0.12f), Color.Transparent),
                                startX = sX,
                                endX = eX,
                            ),
                            topLeft = Offset(sX, 2f),
                            size = Size(eX - sX, size.height - 4f),
                            cornerRadius = CornerRadius(12f),
                            blendMode = BlendMode.Plus,
                        )
                    }
                }

                for (i in 0 until bars) {
                    val norm = i / (bars - 1f)
                    val barMs = (norm * safeDur).toLong()
                    val isChorusBar = chorusRanges.any { it.contains(barMs) }
                    val x = i * (barW + gap) + gap / 2f
                    val seed = 0.30f + 0.44f * abs(sin(i * 0.67f) * sin(i * 0.23f + 1.1f)) + (if (isChorusBar) 0.14f else 0f)
                    val distToHead = abs(norm - fraction)
                    val nearBoost = (1f - (distToHead * 7f).coerceIn(0f, 1f)) * (0.25f + spectrum.bass * 0.55f)
                    val wave = 0.08f * sin(phase + i * 0.35f) * spectrum.energy
                    val amp = (seed + nearBoost + wave).coerceIn(0.14f, 1f)
                    val h = (size.height * 0.82f * amp).coerceAtLeast(barW)

                    val passed = x <= playX
                    val barColor = when {
                        passed && isChorusBar -> chorusGold
                        passed -> Color.White
                        isChorusBar -> chorusGold.copy(alpha = 0.48f)
                        else -> Color.White.copy(alpha = 0.22f)
                    }
                    if (passed || isChorusBar) {
                        val glowCol = if (isChorusBar) chorusGold else accent
                        drawRoundRect(
                            color = glowCol.copy(alpha = if (passed) 0.38f else 0.18f),
                            topLeft = Offset(x - 1.5f, midY - h / 2f - 1.5f),
                            size = Size(barW + 3f, h + 3f),
                            cornerRadius = CornerRadius(barW),
                            blendMode = BlendMode.Plus,
                        )
                    }
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, midY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f),
                    )
                }

                // Glowing playhead orb
                val orbColor = if (inChorus) chorusGold else accent
                val orbRadius = if (dragging) 10.dp.toPx() else 6.5.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(orbColor.copy(alpha = 0.88f), Color.Transparent),
                        center = Offset(playX, midY),
                        radius = orbRadius * 2.8f,
                    ),
                    radius = orbRadius * 2.8f,
                    center = Offset(playX, midY),
                    blendMode = BlendMode.Plus,
                )
                drawLine(
                    color = Color.White,
                    start = Offset(playX, midY - size.height * 0.42f),
                    end = Offset(playX, midY + size.height * 0.42f),
                    strokeWidth = 2.5f,
                    cap = StrokeCap.Round,
                )
                drawCircle(Color.White, radius = orbRadius * 0.55f, center = Offset(playX, midY))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatMs(displayPos),
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .glass(RoundedCornerShape(50), alpha = 0.14f, rim = 0.30f)
                        .clickable(onClick = onQualityClick)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = qualityLabel,
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }

                if (chorusRanges.isNotEmpty() && onJumpChorus != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (inChorus) chorusGold.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f))
                            .border(
                                1.dp,
                                if (inChorus) chorusGold else chorusGold.copy(alpha = 0.55f),
                                RoundedCornerShape(50),
                            )
                            .clickable(onClick = onJumpChorus)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = if (inChorus) "✦ 高潮超频中" else "✦ 空降副歌",
                            color = chorusGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                        )
                    }
                }
            }

            Text(
                text = formatMs(durationMs),
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

fun formatMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}

fun formatCount(count: Long): String = when {
    count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000L -> "%.1f万".format(count / 10_000.0)
    else -> count.toString()
}
