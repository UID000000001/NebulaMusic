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
 * Pre-allocated snapshot of one 512-sample (~11.6ms / 86Hz) FFT analysis hop,
 * stamped in continuous audio sample time so bursty ExoPlayer AudioTrack refills
 * can be smoothly re-timed and sub-frame interpolated at 60–120Hz on the UI thread.
 */
internal class AudioFrame(bandsSize: Int = SpectrumAnalyzer.BANDS, waveSize: Int = 256) {
    var timeSec: Double = 0.0
    var bass: Float = 0f
    var vocal: Float = 0f
    var treble: Float = 0f
    var energy: Float = 0f
    var beatStrength: Float = 0f
    var kickStrength: Float = 0f
    var sparkStrength: Float = 0f
    val bands = FloatArray(bandsSize)
    val waveform = FloatArray(waveSize)
}

/** Output container filled in-place by [AudioTimelineBuffer.sample] with zero heap allocations. */
internal class InterpolatedAudioSample(bandsSize: Int = SpectrumAnalyzer.BANDS, waveSize: Int = 256) {
    var valid: Boolean = false
    var bass: Float = 0f
    var vocal: Float = 0f
    var treble: Float = 0f
    var energy: Float = 0f
    var beatStrength: Float = 0f
    var kickStrength: Float = 0f
    var sparkStrength: Float = 0f
    val bands = FloatArray(bandsSize)
    val waveform = FloatArray(waveSize)
}

/**
 * Lock-free single-producer / single-consumer (SPSC) audio-clock ring timeline with PLL pacing.
 *
 * ExoPlayer's `TeeAudioProcessor` runs ahead of speaker output in bursts (often 80–350ms of PCM
 * dumped in <1ms). Storing every 11.6ms FFT frame in this ring buffer and advancing a smooth
 * real-time playhead eliminates 3–5Hz burst stair-stepping and aligns visuals to speaker output.
 */
internal class AudioTimelineBuffer(
    private val capacity: Int = 256, // power of 2 (~3.0s at 86Hz)
    private val bandsSize: Int = SpectrumAnalyzer.BANDS,
    private val waveSize: Int = 256,
) {
    private val mask = capacity - 1
    private val frames = Array(capacity) { AudioFrame(bandsSize, waveSize) }

    @Volatile var writeSeq: Long = 0L; private set
    @Volatile var generation: Int = 0; private set

    // Consumer-only state (UI thread)
    private var consumerGen = -1
    private var playheadSec = 0.0
    private var consumedEventSeq = 0L
    private var initialized = false

    fun reset() {
        writeSeq = 0L
        generation++
    }

    /** Producer: returns the next pre-allocated slot to fill, then call [commitWrite]. */
    fun acquireWriteSlot(): AudioFrame = frames[((writeSeq + 1L) and mask.toLong()).toInt()]

    /** Producer: publishes the filled slot with release semantics. */
    fun commitWrite() {
        writeSeq += 1L
    }

    /**
     * Consumer (UI vsync): advances [playheadSec] at smooth 1.0x real-time with gentle PLL lock
     * trailing the producer by [targetLeadSec], then linearly interpolates adjacent FFT frames
     * into [out]. Returns true if valid live audio was sampled.
     */
    fun sample(
        dt: Float,
        playing: Boolean,
        out: InterpolatedAudioSample,
        targetLeadSec: Double = 0.085,
    ): Boolean {
        val gen = generation
        val latestSeq = writeSeq
        out.beatStrength = 0f
        out.kickStrength = 0f
        out.sparkStrength = 0f

        if (latestSeq <= 0L) {
            out.valid = false
            return false
        }

        val minSeq = max(1L, latestSeq - capacity + 6L)
        val earliestFrame = frames[(minSeq and mask.toLong()).toInt()]
        val latestFrame = frames[(latestSeq and mask.toLong()).toInt()]
        val earliestSec = earliestFrame.timeSec
        val latestSec = latestFrame.timeSec

        if (gen != consumerGen || !initialized) {
            consumerGen = gen
            initialized = true
            playheadSec = (latestSec - targetLeadSec).coerceIn(earliestSec, latestSec)
            consumedEventSeq = findSeqAtOrBefore(playheadSec, minSeq, latestSeq)
        } else if (playing) {
            val lead = latestSec - playheadSec
            if (lead > 0.60 || lead < -0.15) {
                playheadSec = (latestSec - targetLeadSec).coerceIn(earliestSec, latestSec)
                consumedEventSeq = findSeqAtOrBefore(playheadSec, minSeq, latestSeq)
            } else {
                // Smooth PLL keeps cushion full without ever freezing or speeding noticeably
                val rate = (1.0 + (lead - targetLeadSec) * 1.35).coerceIn(0.88, 1.14)
                playheadSec = (playheadSec + dt.toDouble() * rate).coerceIn(earliestSec, latestSec)
            }
        }

        val seqA = findSeqAtOrBefore(playheadSec, minSeq, latestSeq)
        val seqB = min(latestSeq, seqA + 1L)
        val frameA = frames[(seqA and mask.toLong()).toInt()]
        val frameB = frames[(seqB and mask.toLong()).toInt()]

        val span = frameB.timeSec - frameA.timeSec
        val alpha = if (span > 1e-6) ((playheadSec - frameA.timeSec) / span).toFloat().coerceIn(0f, 1f) else 0f
        val inv = 1f - alpha

        out.bass = frameA.bass * inv + frameB.bass * alpha
        out.vocal = frameA.vocal * inv + frameB.vocal * alpha
        out.treble = frameA.treble * inv + frameB.treble * alpha
        out.energy = frameA.energy * inv + frameB.energy * alpha

        val dstBands = out.bands
        val aBands = frameA.bands
        val bBands = frameB.bands
        for (i in 0 until bandsSize) {
            dstBands[i] = aBands[i] * inv + bBands[i] * alpha
        }

        // Copy nearest waveform frame without allocations
        val wfSrc = if (alpha < 0.5f) frameA.waveform else frameB.waveform
        System.arraycopy(wfSrc, 0, out.waveform, 0, waveSize)

        // Fire discrete beat/kick/spark triggers at their exact musical timestamp (once each)
        if (playing) {
            val startCheck = max(minSeq, consumedEventSeq + 1L)
            if (seqA >= startCheck) {
                var maxBeat = 0f
                var maxKick = 0f
                var maxSpark = 0f
                var s = startCheck
                while (s <= seqA) {
                    val f = frames[(s and mask.toLong()).toInt()]
                    if (f.beatStrength > maxBeat) maxBeat = f.beatStrength
                    if (f.kickStrength > maxKick) maxKick = f.kickStrength
                    if (f.sparkStrength > maxSpark) maxSpark = f.sparkStrength
                    s++
                }
                out.beatStrength = maxBeat
                out.kickStrength = maxKick
                out.sparkStrength = maxSpark
                consumedEventSeq = seqA
            }
        }

        out.valid = true
        return true
    }

    private fun findSeqAtOrBefore(targetSec: Double, minSeq: Long, maxSeq: Long): Long {
        var lo = minSeq
        var hi = maxSeq
        var ans = minSeq
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val t = frames[(mid and mask.toLong()).toInt()].timeSec
            if (t <= targetSec) {
                ans = mid
                lo = mid + 1L
            } else {
                hi = mid - 1L
            }
        }
        return ans
    }
}

/**
 * Real-time 3-channel spectrum & transient analyser fed straight from ExoPlayer's PCM pipeline
 * (TeeAudioProcessor), requiring ZERO microphone / RECORD_AUDIO permission.
 *
 *  PCM → mono → Hann window → radix-2 FFT (2048) → 64 log-spaced bands (dB, normalized)
 *  → Audio-clock-stamped 256-slot SPSC ring timeline (~86Hz native resolution) for silky 120Hz playback.
 */
object SpectrumAnalyzer : TeeAudioProcessor.AudioBufferSink {
    const val FFT_SIZE = 2048
    const val BANDS = 64
    private const val HOP = 512

    internal val timeline = AudioTimelineBuffer(capacity = 256, bandsSize = BANDS, waveSize = 256)

    @Volatile var bands: FloatArray = FloatArray(BANDS); private set
    @Volatile var waveform: FloatArray = FloatArray(256); private set
    @Volatile var bass: Float = 0f; private set
    @Volatile var vocal: Float = 0f; private set
    @Volatile var treble: Float = 0f; private set
    @Volatile var energy: Float = 0f; private set
    @Volatile var lastUpdateNanos: Long = 0; private set

    private var sampleRate = 44100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private val ring = FloatArray(FFT_SIZE)
    private var ringPos = 0
    private var sinceLast = 0
    private var audioClockSec = 0.0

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
    private var bassFluxAvg = 0f
    private var trebleFluxAvg = 0f
    private var lastBeatSec = -1.0
    private var lastKickSec = -1.0
    private var lastSparkSec = -1.0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = max(8000, sampleRateHz)
        channels = max(1, channelCount)
        this.encoding = encoding
        bandEdges = computeEdges(sampleRate)
        ringPos = 0
        sinceLast = 0
        audioClockSec = 0.0
        lastBeatSec = -1.0
        lastKickSec = -1.0
        lastSparkSec = -1.0
        prevMag.fill(0f)
        fluxAvg = 0f
        bassFluxAvg = 0f
        trebleFluxAvg = 0f
        timeline.reset()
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
        if (++sinceLast >= HOP) {
            sinceLast = 0
            analyze()
        }
    }

    private fun analyze() {
        audioClockSec += HOP.toDouble() / sampleRate.toDouble()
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

        val slot = timeline.acquireWriteSlot()
        val out = slot.bands
        var flux = 0f
        var bassFlux = 0f
        var trebleFlux = 0f
        var total = 0f
        var bassAcc = 0f
        var vocalAcc = 0f
        var trebleAcc = 0f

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
            if (d > 0) {
                flux += d
                if (b < 14) bassFlux += d
                if (b >= 42) trebleFlux += d
            }
            prevMag[b] = v
            total += v
            when {
                b < 14 -> bassAcc += v        // ~40..180 Hz (kick & sub)
                b in 18..43 -> vocalAcc += v  // ~250..3200 Hz (vocal & melody core)
                b >= 46 -> trebleAcc += v     // ~4000..16000 Hz (hi-hats & air)
            }
        }

        val curBass = (bassAcc / 14f).coerceIn(0f, 1f)
        val curVocal = (vocalAcc / 26f).coerceIn(0f, 1f)
        val curTreble = (trebleAcc / 18f).coerceIn(0f, 1f)
        val curEnergy = (total / BANDS).coerceIn(0f, 1f)

        slot.timeSec = audioClockSec
        slot.bass = curBass
        slot.vocal = curVocal
        slot.treble = curTreble
        slot.energy = curEnergy

        val wf = slot.waveform
        val wfStep = FFT_SIZE / wf.size
        for (i in wf.indices) wf[i] = ring[(ringPos + i * wfStep) % FFT_SIZE]

        // Audio-sample-clock transient detection (immune to ExoPlayer decode bursts)
        fluxAvg = fluxAvg * 0.94f + flux * 0.06f
        val beatRatio = if (fluxAvg > 1e-4f) flux / fluxAvg else 0f
        if (beatRatio > 1.48f && flux > 0.65f && audioClockSec - lastBeatSec >= 0.20) {
            slot.beatStrength = ((beatRatio - 1.25f) * 0.7f).coerceIn(0.45f, 1.0f)
            lastBeatSec = audioClockSec
        } else {
            slot.beatStrength = 0f
        }

        bassFluxAvg = bassFluxAvg * 0.93f + bassFlux * 0.07f
        val kickRatio = if (bassFluxAvg > 1e-4f) bassFlux / bassFluxAvg else 0f
        if (kickRatio > 1.52f && bassFlux > 0.20f && audioClockSec - lastKickSec >= 0.22) {
            slot.kickStrength = ((kickRatio - 1.25f) * 0.65f).coerceIn(0.45f, 1.0f)
            lastKickSec = audioClockSec
        } else {
            slot.kickStrength = 0f
        }

        trebleFluxAvg = trebleFluxAvg * 0.93f + trebleFlux * 0.07f
        val sparkRatio = if (trebleFluxAvg > 1e-4f) trebleFlux / trebleFluxAvg else 0f
        if (sparkRatio > 1.60f && trebleFlux > 0.22f && audioClockSec - lastSparkSec >= 0.15) {
            slot.sparkStrength = ((sparkRatio - 1.3f) * 0.65f).coerceIn(0.45f, 1.0f)
            lastSparkSec = audioClockSec
        } else {
            slot.sparkStrength = 0f
        }

        timeline.commitWrite()

        // Keep legacy summary fields updated for non-timeline callers
        bands = out
        waveform = wf
        bass = curBass
        vocal = curVocal
        treble = curTreble
        energy = curEnergy
        lastUpdateNanos = System.nanoTime()
    }

    private fun computeEdges(rate: Int): IntArray {
        val minF = 40.0; val maxF = min(16000.0, rate / 2.0)
        return IntArray(BANDS + 1) { i ->
            val f = minF * (maxF / minF).pow(i / BANDS.toDouble())
            (f / rate * FFT_SIZE).toInt().coerceIn(1, FFT_SIZE / 2)
        }
    }
}
