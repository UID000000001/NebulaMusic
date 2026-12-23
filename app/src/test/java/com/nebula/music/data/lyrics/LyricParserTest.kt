package com.nebula.music.data.lyrics

import com.nebula.music.data.model.ChorusRange
import com.nebula.music.data.model.LyricLine
import com.nebula.music.data.model.LyricWord
import com.nebula.music.ui.player.lineProgress
import com.nebula.music.ui.player.secondaryLines
import com.nebula.music.ui.player.sungChars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricParserTest {

    @Test
    fun parseLrcHandlesMultiTimestampsFractionsAndSkipsJsonCredits() {
        val raw = """
            {"t":0,"c":[{"tx":"作词: Test"}]}
            [01:02.345][00:01.5]Hello Nebula
            [00:10.25]Second line
        """.trimIndent()

        val parsed = LyricParser.parseLrc(raw)
        assertEquals(3, parsed.size)
        assertEquals(1_500L to "Hello Nebula", parsed[0])
        assertEquals(10_250L to "Second line", parsed[1])
        assertEquals(62_345L to "Hello Nebula", parsed[2])
    }

    @Test
    fun parseYrcMergesTranslationAndRomanizationWithDrift() {
        val yrc = "[1000,2000](1000,800,0)星(1800,1200,0)空"
        val tlyric = "[00:01.08]Starry Sky"
        val romalrc = "[00:00.95]hoshizora"

        val lyrics = LyricParser.parse(lrc = null, yrc = yrc, translation = tlyric, romanization = romalrc)
        assertTrue(lyrics.isWordLevel)
        assertEquals(1, lyrics.lines.size)
        val line = lyrics.lines.first()
        assertEquals("星空", line.text)
        assertEquals(2, line.words.size)
        assertEquals("Starry Sky", line.translation)
        assertEquals("hoshizora", line.romanization)
        assertTrue(lyrics.hasTranslation)
        assertTrue(lyrics.hasRomanization)
    }

    @Test
    fun synthesizeWordsSplitsCjkCharsAndLatinWordsMonotonically() {
        val words = LyricParser.synthesizeWords("星云 Nebula Hi", start = 2000L, duration = 4000L)
        assertEquals(listOf("星", "云", " ", "Nebula ", "Hi"), words.map { it.text })
        for (i in 1 until words.size) {
            assertTrue(words[i].startMs >= words[i - 1].startMs)
            assertTrue(words[i].durationMs >= 40L)
        }
    }

    @Test
    fun sungCharsAndLineProgressInterpolateWithinWordBoundaries() {
        val line = LyricLine(
            startMs = 1000L,
            durationMs = 2000L,
            text = "AB CD",
            words = listOf(
                LyricWord(1000L, 1000L, "AB "),
                LyricWord(2000L, 1000L, "CD"),
            ),
        )
        assertEquals(0f, sungChars(line, 500L), 1e-4f)
        assertEquals(1.5f, sungChars(line, 1500L), 1e-4f)
        assertEquals(4.0f, sungChars(line, 2500L), 1e-4f)
        assertEquals(5.0f, sungChars(line, 4000L), 1e-4f)
        assertEquals(0.8f, lineProgress(line, 2500L), 1e-4f)
    }

    @Test
    fun secondaryLinesRespectsSubModeSelection() {
        val line = LyricLine(
            startMs = 0L,
            durationMs = 1000L,
            text = "夜に駆ける",
            words = emptyList(),
            translation = "奔向夜晚",
            romanization = "yoru ni kakeru",
        )
        assertEquals(listOf("奔向夜晚"), line.secondaryLines(0))
        assertEquals(listOf("yoru ni kakeru"), line.secondaryLines(1))
        assertEquals(listOf("yoru ni kakeru", "奔向夜晚"), line.secondaryLines(2))
        assertTrue(line.secondaryLines(3).isEmpty())

        val empty = LyricParser.parse(null, null, null, null)
        assertTrue(empty.lines.isEmpty())
        assertNull(empty.lines.firstOrNull())
    }

    @Test
    fun chorusRangeChecksInclusiveBounds() {
        val range = ChorusRange(45_000L, 78_000L)
        assertFalse(range.contains(44_999L))
        assertTrue(range.contains(45_000L))
        assertTrue(range.contains(60_000L))
        assertTrue(range.contains(78_000L))
        assertFalse(range.contains(78_001L))
    }
}
