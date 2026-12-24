package com.nebula.music.ui

import androidx.media3.common.Player
import com.nebula.music.audio.AudioTimelineBuffer
import com.nebula.music.audio.InterpolatedAudioSample
import com.nebula.music.mergeSearchHistory
import com.nebula.music.playback.nextPlayMode
import com.nebula.music.ui.fx.SpringPulse
import com.nebula.music.ui.fx.bayer4Threshold
import com.nebula.music.ui.player.computeSheetDragProgress
import com.nebula.music.ui.player.formatCount
import com.nebula.music.ui.player.formatMs
import com.nebula.music.ui.player.settleSheetTarget
import com.nebula.music.ui.player.typographyWatermarkSizeSp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {

    @Test
    fun bayer4ThresholdMatchesStandard4x4OrderedMatrix() {
        val expected = arrayOf(
            intArrayOf(0, 8, 2, 10),
            intArrayOf(12, 4, 14, 6),
            intArrayOf(3, 11, 1, 9),
            intArrayOf(15, 7, 13, 5),
        )
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                val want = (expected[y][x] + 0.5f) / 16f
                assertEquals("Mismatch at ($x, $y)", want, bayer4Threshold(x, y), 1e-5f)
                // Tiling wraps cleanly across quadrants and negative indices
                assertEquals(want, bayer4Threshold(x + 4, y + 8), 1e-5f)
                assertEquals(want, bayer4Threshold(x - 4, y - 4), 1e-5f)
            }
        }
    }

    @Test
    fun nextPlayModeCyclesListToSingleToShuffleToList() {
        val step1 = nextPlayMode(Player.REPEAT_MODE_ALL, shuffle = false)
        assertEquals(Player.REPEAT_MODE_ONE to false, step1)

        val step2 = nextPlayMode(step1.first, step1.second)
        assertEquals(Player.REPEAT_MODE_ALL to true, step2)

        val step3 = nextPlayMode(step2.first, step2.second)
        assertEquals(Player.REPEAT_MODE_ALL to false, step3)
    }

    @Test
    fun formattersHandleEdgeCases() {
        assertEquals("00:00", formatMs(-100L))
        assertEquals("00:00", formatMs(0L))
        assertEquals("01:05", formatMs(65_000L))
        assertEquals("999", formatCount(999L))
        assertEquals("1.3万", formatCount(12_500L))
        assertEquals("1.5亿", formatCount(150_000_000L))
    }

    @Test
    fun sheetDragProgressTracksFullRangeSmoothlyWithoutStalling() {
        // Continuous upward drag from collapsed (0f) across 0.31 all the way to 1f
        assertEquals(0.0f, computeSheetDragProgress(0f, 1500f, 1500f, 1500f), 1e-4f)
        assertEquals(0.5f, computeSheetDragProgress(0f, 1500f, 750f, 1500f), 1e-4f)
        assertEquals(1.0f, computeSheetDragProgress(0f, 1500f, 0f, 1500f), 1e-4f)
        // Clamps when dragging past top/bottom bounds
        assertEquals(1.0f, computeSheetDragProgress(0f, 1500f, -200f, 1500f), 1e-4f)
        assertEquals(0.0f, computeSheetDragProgress(1f, 100f, 2000f, 1500f), 1e-4f)
        // Continuous downward drag from expanded (1f) across 0.18 all the way to 0f
        assertEquals(0.2f, computeSheetDragProgress(1f, 100f, 1300f, 1500f), 1e-4f)
    }

    @Test
    fun settleSheetTargetAlwaysResolvesToZeroOrOne() {
        assertEquals(1f, settleSheetTarget(0.2f, velocityY = -1000f), 0f)
        assertEquals(0f, settleSheetTarget(0.8f, velocityY = 1000f), 0f)
        assertEquals(1f, settleSheetTarget(0.5f, velocityY = 0f), 0f)
        assertEquals(0f, settleSheetTarget(0.3f, velocityY = 0f), 0f)
    }

    @Test
    fun typographyWatermarkSizeShrinksMonotonicallyForLongerLyrics() {
        val short = typographyWatermarkSizeSp(4)
        val medium = typographyWatermarkSizeSp(12)
        val long = typographyWatermarkSizeSp(20)
        val veryLong = typographyWatermarkSizeSp(36)
        assertTrue(short > medium && medium > long && long > veryLong && veryLong >= 24)
    }

    @Test
    fun springPulseRisesSmoothlyWithoutOneFrameSnapAndSettlesCleanly() {
        val spring = SpringPulse(omega = 21.0f, zeta = 0.90f)
        spring.impulse(1f)
        // Impulse injects velocity only; position must NOT teleport on frame 0
        assertEquals(0f, spring.value, 1e-6f)

        var peak = 0f
        var peakStep = 0
        val dt = 1f / 120f
        for (i in 1..120) {
            val v = spring.step(dt)
            assertTrue("Spring value must never go negative: $v", v >= 0f)
            if (v > peak) {
                peak = v
                peakStep = i
            }
        }
        // Snappy ~45–65ms rise (5..8 frames at 120Hz), near unit amplitude
        assertTrue("Expected snappy multi-frame rise, peaked at frame $peakStep", peakStep in 4..10)
        assertTrue("Expected peak near 1.0, got $peak", peak in 0.85f..1.20f)
        // After 1 second total, spring settles cleanly near zero
        assertTrue("Expected spring to settle near 0, got ${spring.value}", spring.value < 0.01f)
    }

    @Test
    fun audioTimelineSmoothlyInterpolatesBurstyFftWritesAt120Hz() {
        val timeline = AudioTimelineBuffer(capacity = 64, bandsSize = 8, waveSize = 16)
        val out = InterpolatedAudioSample(bandsSize = 8, waveSize = 16)

        // Simulate a 200ms ExoPlayer decode burst dumped all at once (20 FFT hops at 10ms each)
        for (i in 1..20) {
            val slot = timeline.acquireWriteSlot()
            slot.timeSec = i * 0.010
            slot.bass = i / 20f
            slot.kickStrength = if (i == 16) 0.9f else 0f
            slot.beatStrength = 0f
            slot.sparkStrength = 0f
            slot.bands.fill(i / 20f)
            timeline.commitWrite()
        }

        // First sample locks playhead to latest - 0.085s = 0.115s (midway between frame 11 and 12!)
        assertTrue(timeline.sample(dt = 1f / 120f, playing = true, out = out, targetLeadSec = 0.085))
        val firstBass = out.bass
        assertTrue("Expected interpolated start bass near 0.575, got $firstBass", firstBass in 0.50f..0.65f)

        // Advance at 120Hz through the queued burst with ZERO new writes: bass must increase smoothly
        // every single frame and the kick at frame 16 must fire exactly once!
        var prevBass = firstBass
        var kickFires = 0
        var monotonicSteps = 0
        repeat(10) {
            assertTrue(timeline.sample(dt = 1f / 120f, playing = true, out = out, targetLeadSec = 0.085))
            if (out.bass > prevBass) monotonicSteps++
            if (out.kickStrength > 0f) kickFires++
            prevBass = out.bass
        }
        assertTrue("Expected smooth continuous progression across 120Hz frames, got $monotonicSteps", monotonicSteps >= 8)
        assertEquals("Kick event inside burst must fire exactly once at its timestamp", 1, kickFires)
    }

    @Test
    fun mergeSearchHistoryTrimsDeduplicatesAndCapsLimit() {
        val initial = listOf("周杰伦", "YOASOBI", "林俊杰")
        // Blank input leaves existing intact
        assertEquals(initial, mergeSearchHistory(initial, "   ", limit = 16))
        // Case-insensitive deduplication moves newest casing to index 0
        assertEquals(listOf("yoasobi", "周杰伦", "林俊杰"), mergeSearchHistory(initial, " yoasobi ", limit = 16))
        // Enforces max history size
        assertEquals(listOf("陈奕迅", "周杰伦", "YOASOBI"), mergeSearchHistory(initial, "陈奕迅", limit = 3))
    }
}
