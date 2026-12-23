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
import kotlin.math.E
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Critically-damped 2nd-order spring impulse envelope (`x'' + 2ζω x' + ω² x = 0`).
 *
 * Unlike a 1-frame `0 -> 1` jump with linear sawtooth decay (which looks choppy and stroby
 * on 60–120Hz displays), injecting velocity produces a C1-continuous rise over `~1/ω` s
 * (~65–85ms) followed by a silky exponential settle back to rest with zero sharp corners.
 */
internal class SpringPulse(
    private val omega: Float,
    private val zeta: Float = 0.96f,
) {
    var value: Float = 0f
        private set
    private var velocity: Float = 0f

    /** Injects a smooth velocity kick targeting peak amplitude [strength] without snapping [value]. */
    fun impulse(strength: Float = 1f) {
        val target = strength.coerceIn(0f, 1.35f)
        val headroom = (target - value).coerceAtLeast(0.28f * target)
        val kickVel = headroom * omega * E.toFloat()
        velocity = max(velocity, 0f) + kickVel
    }

    /** Advances the spring using 4ms sub-steps for identical trajectories at 60/90/120/144Hz. */
    fun step(dt: Float): Float {
        var remaining = dt.coerceIn(0f, 0.1f)
        val maxSub = 0.004f
        while (remaining > 0f) {
            val h = if (remaining > maxSub) maxSub else remaining
            val acc = -2f * zeta * omega * velocity - omega * omega * value
            velocity += acc * h
            value += velocity * h
            if (value < 0f) {
                value = 0f
                if (velocity < 0f) velocity = 0f
            } else if (value > 1.35f) {
                value = 1.35f
                if (velocity > 0f) velocity = 0f
            }
            remaining -= h
        }
        if (value < 0.0005f && kotlin.math.abs(velocity) < 0.001f) {
            value = 0f
            velocity = 0f
        }
        return value
    }

    fun reset() {
        value = 0f
        velocity = 0f
    }
}

private fun expLerp(current: Float, target: Float, rate: Float, dt: Float): Float {
    val alpha = 1f - exp(-rate * dt)
    return current + (target - current) * alpha
}

/**
 * Frame-driven 3-channel audio dynamics + 64-band FFT ballistics with C1-continuous
 * 2-stage low-pass filtering and critically-damped spring impulses.
 *
 * Exposes separated smoothed channels:
 *  - [bass] + [kickPulse]  : Low-end drums (40–180 Hz)
 *  - [vocal]               : Mid-range vocal presence envelope (250–3200 Hz)
 *  - [treble] + [sparkPulse]: High-frequency shimmer (4000–16000 Hz)
 *  - [kickWave] / [kickWaveAlpha]: Monotonic expanding shock-ring progress & bell-curve alpha
 *  - [chorusEnergy]        : Smooth 0..1 envelope when inside an official NetEase chorus range
 *
 * Drawing code reads [frame] so canvases redraw every vsync WITHOUT recomposing.
 */
@Stable
class SpectrumState {
    val values = FloatArray(SpectrumAnalyzer.BANDS)
    val peaks = FloatArray(SpectrumAnalyzer.BANDS)
    private val stage1Bands = FloatArray(SpectrumAnalyzer.BANDS)

    var bass = 0f; private set
    var vocal = 0f; private set
    var treble = 0f; private set
    var energy = 0f; private set
    var pulse = 0f; private set
    var kickPulse = 0f; private set
    var sparkPulse = 0f; private set
    var chorusEnergy = 0f; private set
    var rotation = 0f; private set
    var elapsedSec = 0f; private set

    /** Monotonic cubic ease-out expanding shockwave (0..1) and smooth bell-curve opacity (0..1). */
    var kickWave = 0f; private set
    var kickWaveAlpha = 0f; private set

    /** Effective drive multiplier combining user intensity & chorus overdrive. */
    var drive = 1f; private set

    var frame by mutableLongStateOf(0L); private set
    var kickSequence = 0L; private set
    var sparkSequence = 0L; private set

    private var bassS1 = 0f
    private var vocalS1 = 0f
    private var trebleS1 = 0f
    private var energyS1 = 0f

    private val pulseSpring = SpringPulse(omega = 12.0f, zeta = 0.96f)
    private val kickSpring = SpringPulse(omega = 13.5f, zeta = 0.95f)
    private val sparkSpring = SpringPulse(omega = 16.0f, zeta = 0.95f)

    private var kickWaveAge = 1f
    private var lastBeat = 0L
    private var lastKick = 0L
    private var lastSpark = 0L
    private var lastNanos = 0L
    var onBeat: (() -> Unit)? = null

    fun tick(now: Long, playing: Boolean, intensity: Float, inChorus: Boolean) {
        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = now

        val chorusTarget = if (playing && inChorus) 1f else 0f
        chorusEnergy = expLerp(chorusEnergy, chorusTarget, 2.4f, dt)
        drive = intensity * (1f + chorusEnergy * 0.45f)

        val fresh = playing && now - SpectrumAnalyzer.lastUpdateNanos < 450_000_000L
        val raw = SpectrumAnalyzer.bands
        for (i in values.indices) {
            val target = if (fresh) (raw[i] * (0.75f + 0.25f * drive)).coerceIn(0f, 1.25f) else 0f
            val r1 = if (target > stage1Bands[i]) 22f else 7.5f
            stage1Bands[i] = expLerp(stage1Bands[i], target, r1, dt)
            val r2 = if (stage1Bands[i] > values[i]) 16f else 9.0f
            values[i] = expLerp(values[i], stage1Bands[i], r2, dt)
            peaks[i] = if (values[i] > peaks[i]) values[i] else max(0f, peaks[i] - dt * 0.32f)
        }

        val tb = if (fresh) SpectrumAnalyzer.bass else 0f
        val tv = if (fresh) SpectrumAnalyzer.vocal else 0f
        val tt = if (fresh) SpectrumAnalyzer.treble else 0f
        val te = if (fresh) SpectrumAnalyzer.energy else 0f

        // Dual-stage cascaded low-pass filtering eliminates PCM buffer-burst stair-stepping
        bassS1 = expLerp(bassS1, tb, if (tb > bassS1) 17f else 9f, dt)
        bass = expLerp(bass, bassS1, 11.5f, dt)

        vocalS1 = expLerp(vocalS1, tv, if (tv > vocalS1) 14f else 8f, dt)
        vocal = expLerp(vocal, vocalS1, 9.5f, dt)

        trebleS1 = expLerp(trebleS1, tt, if (tt > trebleS1) 19f else 10f, dt)
        treble = expLerp(treble, trebleS1, 12.5f, dt)

        energyS1 = expLerp(energyS1, te, 12f, dt)
        energy = expLerp(energy, energyS1, 8.5f, dt)

        if (fresh && SpectrumAnalyzer.beatCount != lastBeat) {
            lastBeat = SpectrumAnalyzer.beatCount
            pulseSpring.impulse(0.95f)
            onBeat?.invoke()
        }
        if (fresh && SpectrumAnalyzer.kickCount != lastKick) {
            lastKick = SpectrumAnalyzer.kickCount
            kickSpring.impulse(1.0f)
            kickSequence++
            // Only spawn a new outward shock ring once the previous wave has nearly dissolved
            if (kickWaveAge >= 0.85f) {
                kickWaveAge = 0f
            }
        }
        if (fresh && SpectrumAnalyzer.sparkCount != lastSpark) {
            lastSpark = SpectrumAnalyzer.sparkCount
            sparkSpring.impulse(0.95f)
            sparkSequence++
        }

        pulse = pulseSpring.step(dt).coerceIn(0f, 1.15f)
        kickPulse = kickSpring.step(dt).coerceIn(0f, 1.15f)
        sparkPulse = sparkSpring.step(dt).coerceIn(0f, 1.15f)

        if (kickWaveAge < 1f) {
            kickWaveAge = (kickWaveAge + dt / 0.68f).coerceAtMost(1f)
            val inv = 1f - kickWaveAge
            kickWave = 1f - inv * inv * inv
            kickWaveAlpha = sin(kickWaveAge * PI.toFloat()).coerceAtLeast(0f) * (1f - kickWaveAge * 0.45f)
        } else {
            kickWave = 1f
            kickWaveAlpha = 0f
        }

        elapsedSec += dt * (1f + bass * 0.38f * drive)
        rotation += dt * (8f + bass * 20f * drive)
        frame = now
    }
}

@Composable
fun rememberSpectrumState(
    playing: Boolean,
    intensity: Float = 1f,
    inChorus: Boolean = false,
): SpectrumState {
    val state = remember { SpectrumState() }
    val isPlaying by rememberUpdatedState(playing)
    val curIntensity by rememberUpdatedState(intensity)
    val curChorus by rememberUpdatedState(inChorus)
    LaunchedEffect(state) {
        while (true) withFrameNanos {
            state.tick(it, isPlaying, curIntensity, curChorus)
        }
    }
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
        val inner = size.minDimension * innerRadiusFraction *
            (1f + (state.kickPulse * 0.030f + state.bass * 0.015f) * state.drive.coerceAtMost(1.35f))
        val maxLen = size.minDimension * 0.5f - inner
        val bars = n * 2
        rotate(state.rotation, center) {
            for (i in 0 until bars) {
                val band = if (i < n) i else bars - 1 - i // mirror → symmetric flower
                val v = state.values[band].coerceAtMost(1f)
                val angle = (i / bars.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2
                val len = 4f + v * v * maxLen
                val cs = cos(angle); val sn = sin(angle)
                val start = Offset(center.x + cs * inner, center.y + sn * inner)
                val end = Offset(center.x + cs * (inner + len), center.y + sn * (inner + len))
                val col = lerp(a, b, band / n.toFloat())
                // glow pass + core pass
                drawLine(col.copy(alpha = 0.22f + state.chorusEnergy * 0.14f), start, end, strokeWidth = 9f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
                drawLine(col.copy(alpha = 0.95f), start, end, strokeWidth = 3.2f, cap = StrokeCap.Round)
                // peak dot
                val pk = inner + 6f + state.peaks[band].coerceAtMost(1f) * state.peaks[band].coerceAtMost(1f) * maxLen + 6f
                drawCircle(Color.White.copy(alpha = 0.55f), 1.8f, Offset(center.x + cs * pk, center.y + sn * pk))
            }
        }
        if (state.kickWaveAlpha > 0.01f) {
            val ringR = inner + maxLen * (0.28f + state.kickWave * 0.72f)
            drawCircle(
                color = a.copy(alpha = (state.kickWaveAlpha * 0.30f * state.drive.coerceAtMost(1.35f)).coerceIn(0f, 0.40f)),
                radius = ringR,
                center = center,
                style = Stroke(width = 2.2f + state.chorusEnergy * 2.0f),
                blendMode = BlendMode.Plus,
            )
        }
        val glowAlpha = (0.20f + state.pulse * 0.22f + state.bass * 0.12f).coerceIn(0f, 0.55f)
        drawCircle(
            Brush.radialGradient(
                listOf(a.copy(alpha = 0.0f), a.copy(alpha = glowAlpha), Color.Transparent),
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
            val v = state.values[band].coerceAtMost(1f)
            val h = max(w, v * mid * 0.95f)
            val x = i * (w + gap) + gap / 2
            val brush = Brush.verticalGradient(listOf(b, a), startY = mid - h, endY = mid)
            drawRoundRect(brush, Offset(x, mid - h), Size(w, if (mirror) h * 2 else h), CornerRadius(w / 2))
            val pk = state.peaks[band].coerceAtMost(1f) * mid * 0.95f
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
        val amp = size.height * 0.45f * (0.4f + state.energy * 2f * state.drive).coerceAtMost(1.5f)
        for (i in wf.indices) {
            val x = i / (wf.size - 1f) * size.width
            val y = mid + wf[i] * amp * (if (state.energy > 0.01f) 1f else 0f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color.copy(alpha = 0.28f), style = Stroke(9f), blendMode = BlendMode.Plus)
        drawPath(path, color, style = Stroke(2.4f))
    }
}

/**
 * GPU-cheap particle system: particles burst out of the centre on every detected beat and
 * drift with a subtle vortex, amplified in chorus overdrive mode.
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

    fun draw(scope: DrawScope, now: Long, colors: List<Color>, bass: Float, drive: Float) = with(scope) {
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val r = size.minDimension / 2
        val a = colors.getOrElse(0) { Color.White }
        val b = colors.getOrElse(2) { Color.White }
        if (Random.nextFloat() < (11f + bass * 42f) * dt * drive) burst(1, bass * drive)
        val drag = exp(-1.1f * dt)
        for (i in 0 until capacity) {
            if (life[i] <= 0f) continue
            val sx = -y[i] * 0.35f; val sy = x[i] * 0.35f
            x[i] += (vx[i] + sx) * dt; y[i] += (vy[i] + sy) * dt
            vx[i] *= drag; vy[i] *= drag
            life[i] -= dt * 0.45f
            val l = life[i].coerceAtLeast(0f)
            val p = Offset(center.x + x[i] * r, center.y + y[i] * r)
            val col = lerp(a, b, hue[i])
            drawCircle(col.copy(alpha = l * 0.35f), pSize[i] * 3.0f * (1f + bass * 0.7f * drive), p, blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = l * 0.9f), pSize[i] * 0.8f, p)
        }
    }
}

@Composable
fun ParticleField(state: SpectrumState, colors: List<Color>, modifier: Modifier) {
    val system = remember { ParticleSystem() }
    LaunchedEffect(state) {
        state.onBeat = {
            val count = (24 * state.drive).toInt().coerceIn(8, 60)
            system.burst(count, state.bass * state.drive)
        }
    }
    Canvas(modifier) { system.draw(this, state.frame, colors, state.bass, state.drive) }
}
