package com.nebula.music.ui.fx

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import com.nebula.music.audio.SpectrumAnalyzer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Frame-driven smoothing of the raw FFT bands with attack/decay ballistics, peak-hold caps and a
 * beat "pulse" envelope. Drawing code reads [frame] so it re-draws every vsync WITHOUT recomposing.
 */
@Stable
class SpectrumState {
    val values = FloatArray(SpectrumAnalyzer.BANDS)
    val peaks = FloatArray(SpectrumAnalyzer.BANDS)
    var bass = 0f; private set
    var energy = 0f; private set
    var pulse = 0f; private set
    var rotation = 0f; private set
    var frame by mutableLongStateOf(0L); private set
    private var lastBeat = 0L
    private var lastNanos = 0L
    var onBeat: (() -> Unit)? = null

    fun tick(now: Long, playing: Boolean) {
        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = now
        val fresh = playing && now - SpectrumAnalyzer.lastUpdateNanos < 400_000_000L
        val raw = SpectrumAnalyzer.bands
        for (i in values.indices) {
            val target = if (fresh) raw[i] else 0f
            val k = if (target > values[i]) 28f else 5.5f // fast attack, slow release
            values[i] += (target - values[i]) * (k * dt).coerceAtMost(1f)
            peaks[i] = if (values[i] > peaks[i]) values[i] else max(0f, peaks[i] - dt * 0.35f)
        }
        val tb = if (fresh) SpectrumAnalyzer.bass else 0f
        bass += (tb - bass) * (10f * dt).coerceAtMost(1f)
        energy += ((if (fresh) SpectrumAnalyzer.energy else 0f) - energy) * (8f * dt).coerceAtMost(1f)
        if (fresh && SpectrumAnalyzer.beatCount != lastBeat) {
            lastBeat = SpectrumAnalyzer.beatCount
            pulse = 1f
            onBeat?.invoke()
        }
        pulse = max(0f, pulse - dt * 3.2f)
        rotation += dt * (6f + bass * 40f)
        frame = now
    }
}

@Composable
fun rememberSpectrumState(playing: Boolean): SpectrumState {
    val state = remember { SpectrumState() }
    val isPlaying by rememberUpdatedState(playing)
    LaunchedEffect(state) { while (true) withFrameNanos { state.tick(it, isPlaying) } }
    return state
}

/** Radial mirrored bars + glow ring around the vinyl / cover. */
@Composable
fun CircularSpectrum(state: SpectrumState, colors: List<Color>, modifier: Modifier, innerRadiusFraction: Float = 0.36f) {
    val a = colors.getOrElse(0) { Color.Cyan }
    val b = colors.getOrElse(1) { Color.Magenta }
    Canvas(modifier) {
        state.frame // subscribe to frame ticks
        val n = SpectrumAnalyzer.BANDS
        val center = this.center
        val inner = size.minDimension * innerRadiusFraction * (1f + state.pulse * 0.04f)
        val maxLen = size.minDimension * 0.5f - inner
        val bars = n * 2
        rotate(state.rotation, center) {
            for (i in 0 until bars) {
                val band = if (i < n) i else bars - 1 - i // mirror → symmetric flower
                val v = state.values[band]
                val angle = (i / bars.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2
                val len = 4f + v * v * maxLen
                val cs = cos(angle); val sn = sin(angle)
                val start = Offset(center.x + cs * inner, center.y + sn * inner)
                val end = Offset(center.x + cs * (inner + len), center.y + sn * (inner + len))
                val col = lerp(a, b, band / n.toFloat())
                // glow pass + core pass
                drawLine(col.copy(alpha = 0.22f), start, end, strokeWidth = 9f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
                drawLine(col.copy(alpha = 0.95f), start, end, strokeWidth = 3.2f, cap = StrokeCap.Round)
                // peak dot
                val pk = inner + 6f + state.peaks[band] * state.peaks[band] * maxLen + 6f
                drawCircle(Color.White.copy(alpha = 0.55f), 1.8f, Offset(center.x + cs * pk, center.y + sn * pk))
            }
        }
        drawCircle(
            Brush.radialGradient(
                listOf(a.copy(alpha = 0.0f), a.copy(alpha = 0.25f + state.pulse * 0.35f), Color.Transparent),
                center, inner * 1.25f,
            ),
            inner * 1.25f, center, blendMode = BlendMode.Plus,
        )
    }
}

/** Classic mirrored equalizer with rounded capsules and peak caps. */
@Composable
fun BarSpectrum(state: SpectrumState, colors: List<Color>, modifier: Modifier, bars: Int = 48, mirror: Boolean = true) {
    val a = colors.getOrElse(0) { Color.Cyan }
    val b = colors.getOrElse(1) { Color.Magenta }
    Canvas(modifier) {
        state.frame
        val gap = size.width / bars * 0.35f
        val w = size.width / bars - gap
        val mid = if (mirror) size.height / 2 else size.height
        for (i in 0 until bars) {
            val band = (i * SpectrumAnalyzer.BANDS / bars).coerceAtMost(SpectrumAnalyzer.BANDS - 1)
            val v = state.values[band]
            val h = max(w, v * mid * 0.95f)
            val x = i * (w + gap) + gap / 2
            val brush = Brush.verticalGradient(listOf(b, a), startY = mid - h, endY = mid)
            drawRoundRect(brush, Offset(x, mid - h), Size(w, if (mirror) h * 2 else h), CornerRadius(w / 2))
            val pk = state.peaks[band] * mid * 0.95f
            drawRoundRect(Color.White.copy(alpha = 0.8f), Offset(x, mid - pk - 6f), Size(w, 3f), CornerRadius(2f))
        }
    }
}

/** Oscilloscope-style ribbon from the live waveform. */
@Composable
fun WaveRibbon(state: SpectrumState, color: Color, modifier: Modifier) {
    val path = remember { Path() }
    Canvas(modifier) {
        state.frame
        val wf = SpectrumAnalyzer.waveform
        path.reset()
        val mid = size.height / 2
        val amp = size.height * 0.45f * (0.4f + state.energy * 2f).coerceAtMost(1.4f)
        for (i in wf.indices) {
            val x = i / (wf.size - 1f) * size.width
            val y = mid + wf[i] * amp * (if (state.energy > 0.01f) 1f else 0f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color.copy(alpha = 0.25f), style = Stroke(8f), blendMode = BlendMode.Plus)
        drawPath(path, color, style = Stroke(2.4f))
    }
}

/**
 * GPU-cheap particle system: particles burst out of the centre on every detected beat and
 * drift with a subtle vortex, sized/brightened by the current bass energy.
 */
class ParticleSystem(private val capacity: Int = 260) {
    private val x = FloatArray(capacity); private val y = FloatArray(capacity)
    private val vx = FloatArray(capacity); private val vy = FloatArray(capacity)
    private val life = FloatArray(capacity); private val pSize = FloatArray(capacity)
    private val hue = FloatArray(capacity)
    private var next = 0
    private var last = 0L

    fun burst(count: Int, strength: Float) {
        repeat(count) {
            val i = next; next = (next + 1) % capacity
            val ang = Random.nextFloat() * 2f * PI.toFloat()
            val spd = (0.18f + Random.nextFloat() * 0.5f) * (0.6f + strength)
            x[i] = cos(ang) * 0.3f; y[i] = sin(ang) * 0.3f
            vx[i] = cos(ang) * spd; vy[i] = sin(ang) * spd
            life[i] = 1f; pSize[i] = 1.5f + Random.nextFloat() * 3.5f; hue[i] = Random.nextFloat()
        }
    }

    fun draw(scope: DrawScope, now: Long, colors: List<Color>, bass: Float) = with(scope) {
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val r = size.minDimension / 2
        val a = colors.getOrElse(0) { Color.White }
        val b = colors.getOrElse(2) { Color.White }
        // ambient sparkle
        if (Random.nextFloat() < 0.25f + bass) burst(1, bass)
        for (i in 0 until capacity) {
            if (life[i] <= 0f) continue
            // vortex swirl
            val sx = -y[i] * 0.35f; val sy = x[i] * 0.35f
            x[i] += (vx[i] + sx) * dt; y[i] += (vy[i] + sy) * dt
            vx[i] *= 0.985f; vy[i] *= 0.985f
            life[i] -= dt * 0.45f
            val l = life[i].coerceAtLeast(0f)
            val p = Offset(center.x + x[i] * r, center.y + y[i] * r)
            val col = lerp(a, b, hue[i])
            drawCircle(col.copy(alpha = l * 0.35f), pSize[i] * 3.2f * (1 + bass), p, blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = l * 0.9f), pSize[i] * 0.8f, p)
        }
    }
}

@Composable
fun ParticleField(state: SpectrumState, colors: List<Color>, modifier: Modifier) {
    val system = remember { ParticleSystem() }
    LaunchedEffect(state) { state.onBeat = { system.burst(26, state.bass) } }
    Canvas(modifier) { system.draw(this, state.frame, colors, state.bass) }
}
