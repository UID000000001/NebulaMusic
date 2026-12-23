package com.nebula.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.nebula.music.ui.fx.SpectrumState
import com.nebula.music.ui.fx.glass
import kotlin.math.abs
import kotlin.math.sin

/**
 * Interactive aurora waveform scrubber with live audio-reactive bars, glowing orb playhead,
 * and quality selector chip between elapsed / remaining timestamps.
 */
@Composable
fun WaveformSeekBar(
    position: () -> Long,
    durationMs: Long,
    spectrum: SpectrumState,
    accent: Color,
    qualityLabel: String,
    onQualityClick: () -> Unit,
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

    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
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
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                spectrum.frame
                val bars = 56
                val gap = size.width / bars * 0.36f
                val barW = (size.width / bars) - gap
                val midY = size.height / 2f
                val playX = fraction * size.width

                for (i in 0 until bars) {
                    val norm = i / (bars - 1f)
                    val x = i * (barW + gap) + gap / 2f
                    // deterministic pseudo-waveform sculpted + live spectrum ripple near playhead
                    val seed = 0.32f + 0.45f * abs(sin(i * 0.67f) * sin(i * 0.23f + 1.1f))
                    val distToHead = abs(norm - fraction)
                    val nearBoost = (1f - (distToHead * 7f).coerceIn(0f, 1f)) * (0.25f + spectrum.bass * 0.55f)
                    val wave = 0.08f * sin(phase + i * 0.35f) * spectrum.energy
                    val amp = (seed + nearBoost + wave).coerceIn(0.14f, 1f)
                    val h = (size.height * 0.82f * amp).coerceAtLeast(barW)

                    val passed = x <= playX
                    val color = if (passed) {
                        Color.White
                    } else {
                        Color.White.copy(alpha = 0.24f)
                    }
                    if (passed) {
                        drawRoundRect(
                            color = accent.copy(alpha = 0.38f),
                            topLeft = Offset(x - 1.5f, midY - h / 2f - 1.5f),
                            size = Size(barW + 3f, h + 3f),
                            cornerRadius = CornerRadius(barW),
                            blendMode = BlendMode.Plus,
                        )
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, midY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f),
                    )
                }

                // Glowing playhead orb
                val orbRadius = if (dragging) 10.dp.toPx() else 6.5.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.85f), Color.Transparent),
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
