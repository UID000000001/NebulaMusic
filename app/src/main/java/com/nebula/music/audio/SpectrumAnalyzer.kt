package com.nebula.music.audio

import androidx.media3.common.C
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time spectrum analyser fed straight from ExoPlayer's PCM pipeline (TeeAudioProcessor),
 * so no RECORD_AUDIO / Visualizer permission is needed.
 *
 *  PCM → mono → Hann window → radix-2 FFT (2048) → 64 log-spaced bands (dB, normalized)
 *  + bass energy + simple spectral-flux beat detector.
 */
object SpectrumAnalyzer : TeeAudioProcessor.AudioBufferSink {
    const val FFT_SIZE = 2048
    const val BANDS = 64
    private const val HOP = 1024

    @Volatile var bands: FloatArray = FloatArray(BANDS); private set
    @Volatile var waveform: FloatArray = FloatArray(256); private set
    @Volatile var bass: Float = 0f; private set
    @Volatile var energy: Float = 0f; private set
    /** Monotonic counter incremented on every detected beat. */
    @Volatile var beatCount: Long = 0; private set
    @Volatile var lastUpdateNanos: Long = 0; private set

    private var sampleRate = 44100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private val ring = FloatArray(FFT_SIZE)
    private var ringPos = 0
    private var sinceLast = 0

    private val re = DoubleArray(FFT_SIZE)
    private val im = DoubleArray(FFT_SIZE)
    private val window = DoubleArray(FFT_SIZE) { 0.5 * (1 - cos(2 * PI * it / (FFT_SIZE - 1))) }
    private val cosTable = DoubleArray(FFT_SIZE / 2) { cos(-2 * PI * it / FFT_SIZE) }
    private val sinTable = DoubleArray(FFT_SIZE / 2) { sin(-2 * PI * it / FFT_SIZE) }
    private val bitRev = IntArray(FFT_SIZE).also { rev ->
        val bits = (ln(FFT_SIZE.toDouble()) / ln(2.0)).toInt()
        for (i in 0 until FFT_SIZE) {
            var x = i; var r = 0
            repeat(bits) { r = (r shl 1) or (x and 1); x = x shr 1 }
            rev[i] = r
        }
    }
    private var bandEdges = computeEdges(44100)
    private val prevMag = FloatArray(BANDS)
    private var fluxAvg = 0f
    private var lastBeatNanos = 0L

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = sampleRateHz
        channels = max(1, channelCount)
        this.encoding = encoding
        bandEdges = computeEdges(sampleRateHz)
        ringPos = 0; sinceLast = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val buf = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frameBytes = 2 * channels
                while (buf.remaining() >= frameBytes) {
                    var acc = 0f
                    repeat(channels) { acc += buf.short / 32768f }
                    push(acc / channels)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frameBytes = 4 * channels
                while (buf.remaining() >= frameBytes) {
                    var acc = 0f
                    repeat(channels) { acc += buf.float }
                    push(acc / channels)
                }
            }
            else -> Unit
        }
    }

    private fun push(sample: Float) {
        ring[ringPos] = sample
        ringPos = (ringPos + 1) % FFT_SIZE
        if (++sinceLast >= HOP) { sinceLast = 0; analyze() }
    }

    private fun analyze() {
        for (i in 0 until FFT_SIZE) {
            val s = ring[(ringPos + i) % FFT_SIZE]
            val j = bitRev[i]
            re[j] = s * window[i]; im[j] = 0.0
        }
        // iterative radix-2 Cooley–Tukey
        var size = 2
        while (size <= FFT_SIZE) {
            val half = size / 2
            val step = FFT_SIZE / size
            var start = 0
            while (start < FFT_SIZE) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]; val wi = sinTable[k]
                    val l = j + half
                    val tr = wr * re[l] - wi * im[l]
                    val ti = wr * im[l] + wi * re[l]
                    re[l] = re[j] - tr; im[l] = im[j] - ti
                    re[j] += tr; im[j] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }

        val out = FloatArray(BANDS)
        var flux = 0f
        var total = 0f
        for (b in 0 until BANDS) {
            val lo = bandEdges[b]; val hi = max(lo + 1, bandEdges[b + 1])
            var peak = 0.0
            for (k in lo until min(hi, FFT_SIZE / 2)) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                if (m > peak) peak = m
            }
            // dB → 0..1, with gentle high-frequency tilt so treble isn't invisible
            val db = 20 * log10(peak / (FFT_SIZE / 4.0) + 1e-9)
            val tilt = 1f + b / BANDS.toFloat() * 0.6f
            val v = (((db + 72) / 66).toFloat() * tilt).coerceIn(0f, 1f)
            out[b] = v
            val d = v - prevMag[b]
            if (d > 0) flux += d
            prevMag[b] = v
            total += v
        }
        bands = out
        bass = (out[0] + out[1] + out[2] + out[3] + out[4] + out[5]) / 6f
        energy = total / BANDS

        val wf = FloatArray(256)
        for (i in 0 until 256) wf[i] = ring[(ringPos + i * (FFT_SIZE / 256)) % FFT_SIZE]
        waveform = wf

        val now = System.nanoTime()
        fluxAvg = fluxAvg * 0.92f + flux * 0.08f
        if (flux > fluxAvg * 1.6f && flux > 1.2f && now - lastBeatNanos > 220_000_000L) {
            beatCount++
            lastBeatNanos = now
        }
        lastUpdateNanos = now
    }

    private fun computeEdges(rate: Int): IntArray {
        val minF = 40.0; val maxF = min(16000.0, rate / 2.0)
        return IntArray(BANDS + 1) { i ->
            val f = minF * (maxF / minF).pow(i / BANDS.toDouble())
            (f / rate * FFT_SIZE).toInt().coerceIn(1, FFT_SIZE / 2)
        }
    }
}
