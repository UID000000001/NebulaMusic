package com.nebula.music.ui

import androidx.media3.common.Player
import com.nebula.music.playback.nextPlayMode
import com.nebula.music.ui.fx.bayer4Threshold
import com.nebula.music.ui.player.formatCount
import com.nebula.music.ui.player.formatMs
import org.junit.Assert.assertEquals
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
}
