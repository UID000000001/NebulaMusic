package com.nebula.music.ui.fx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.nebula.music.ui.theme.ArtColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Mobile-native interactive FX state: spawns chromatic harmonic shockwaves & micro-sparks
 * wherever the user taps or swipes on the screen without blocking child gestures.
 */
@Stable
class TouchRippleController {
    private val cap = 16
    private val rx = FloatArray(cap)
    private val ry = FloatArray(cap)
    private val bornNanos = LongArray(cap)
    private var idx = 0

    // tiny orbital spark burst per tap
    private val sCap = 72
    private val sx = FloatArray(sCap)
    private val sy = FloatArray(sCap)
    private val svx = FloatArray(sCap)
    private val svy = FloatArray(sCap)
    private val sLife = FloatArray(sCap)
    private var sIdx = 0
    private var lastDraw = 0L

    fun spawn(pos: Offset) {
        val now = System.nanoTime()
        rx[idx] = pos.x
        ry[idx] = pos.y
        bornNanos[idx] = now
        idx = (idx + 1) % cap
        repeat(9) {
            val k = sIdx; sIdx = (sIdx + 1) % sCap
            val ang = Random.nextFloat() * 2f * PI.toFloat()
            val spd = 80f + Random.nextFloat() * 210f
            sx[k] = pos.x; sy[k] = pos.y
            svx[k] = cos(ang) * spd; svy[k] = sin(ang) * spd
            sLife[k] = 1f
        }
    }

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, now: Long, accent: Color, primary: Color) = with(scope) {
        val dt = if (lastDraw == 0L) 0.016f else ((now - lastDraw) / 1e9f).coerceIn(0f, 0.05f)
        lastDraw = now

        for (i in 0 until cap) {
            val b = bornNanos[i]
            if (b == 0L) continue
            val age = (now - b) / 1e9f
            if (age < 0f || age > 0.85f) continue
            val p = age / 0.85f
            val ease = 1f - (1f - p) * (1f - p) * (1f - p)
            val radius = 16f + ease * 210f
            val alpha = (1f - p) * 0.72f
            val center = Offset(rx[i], ry[i])
            // Chromatic split dual rings (cyan / accent offset)
            drawCircle(
                color = Color(0xFF4DFFEA).copy(alpha = alpha * 0.55f),
                radius = radius * 1.03f,
                center = center,
                style = Stroke(width = (1f - p) * 5.5f),
                blendMode = BlendMode.Plus,
            )
            drawCircle(
                color = accent.copy(alpha = alpha),
                radius = radius,
                center = center,
                style = Stroke(width = (1f - p) * 3.5f),
                blendMode = BlendMode.Plus,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(primary.copy(alpha = alpha * 0.25f), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
                blendMode = BlendMode.Plus,
            )
        }

        for (k in 0 until sCap) {
            if (sLife[k] <= 0f) continue
            sx[k] += svx[k] * dt
            sy[k] += svy[k] * dt
            svx[k] *= 0.94f
            svy[k] *= 0.94f
            sLife[k] -= dt * 1.8f
            val l = sLife[k].coerceAtLeast(0f)
            drawCircle(Color.White.copy(alpha = l * 0.9f), radius = 2.4f * l, center = Offset(sx[k], sy[k]), blendMode = BlendMode.Plus)
            drawCircle(accent.copy(alpha = l * 0.45f), radius = 7f * l, center = Offset(sx[k], sy[k]), blendMode = BlendMode.Plus)
        }
    }
}

/**
 * Pass-through pointer observer (Initial pass, never consumes!) so touch shockwaves work
 * seamlessly over buttons, sliders, vinyl scratching, and lyrics.
 */
fun Modifier.observeTouchRipples(enabled: Boolean, controller: TouchRippleController): Modifier =
    if (!enabled) this else this.pointerInput(controller) {
        var lastMoveNanos = 0L
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val now = System.nanoTime()
                event.changes.forEach { ch ->
                    if (ch.pressed && !ch.previousPressed) {
                        controller.spawn(ch.position)
                        lastMoveNanos = now
                    } else if (ch.pressed && now - lastMoveNanos > 160_000_000L) {
                        controller.spawn(ch.position)
                        lastMoveNanos = now
                    }
                }
            }
        }
    }

/**
 * Full-screen non-blocking visual FX layer:
 *  - Beat Lens-Tear / Chromatic Edge Flash on heavy Kicks & Chorus climax
 *  - Touch Harmonic Shockwaves
 */
@Composable
fun InteractiveFxOverlay(
    spectrum: SpectrumState,
    artColors: ArtColors,
    ripples: TouchRippleController,
    beatLensEnabled: Boolean,
    touchRipplesEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) {
        val now = spectrum.frame
        if (touchRipplesEnabled) {
            ripples.draw(this, now, artColors.accent, artColors.primary)
        }
        if (beatLensEnabled) {
            val kick = (spectrum.kickPulse * spectrum.drive).coerceIn(0f, 1.5f)
            val chorus = spectrum.chorusEnergy
            if (kick > 0.04f || chorus > 0.05f) {
                val edgeAlpha = (kick * 0.22f + chorus * 0.14f).coerceIn(0f, 0.42f)
                // Chromatic RGB peripheral bloom pulse
                drawRect(
                    brush = Brush.radialGradient(
                        0.55f to Color.Transparent,
                        0.88f to artColors.accent.copy(alpha = edgeAlpha * 0.55f),
                        1.0f to Color(0xFF4DFFEA).copy(alpha = edgeAlpha * 0.85f),
                        center = center,
                        radius = size.maxDimension * 0.72f,
                    ),
                    blendMode = BlendMode.Plus,
                )
                // Center shock ring on punchy kicks
                if (kick > 0.15f) {
                    val ringProgress = 1f - spectrum.kickPulse
                    val r = size.minDimension * (0.28f + ringProgress * 0.52f)
                    drawCircle(
                        color = artColors.accent.copy(alpha = (1f - ringProgress) * 0.24f * spectrum.drive.coerceAtMost(1.4f)),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2.5f + chorus * 3f),
                        blendMode = BlendMode.Plus,
                    )
                }
            }
        }
    }
}

@Composable
fun rememberTouchRippleController(): TouchRippleController = remember { TouchRippleController() }
