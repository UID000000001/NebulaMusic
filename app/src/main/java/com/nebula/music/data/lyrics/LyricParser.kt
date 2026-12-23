package com.nebula.music.data.lyrics

import com.nebula.music.data.model.LyricLine
import com.nebula.music.data.model.LyricWord
import com.nebula.music.data.model.Lyrics

/**
 * Parses NetEase lyrics:
 *  - yrc      : "[start,dur](wStart,wDur,0)word..."  → real per-word karaoke timing
 *  - lrc      : "[mm:ss.xx]text"                     → per-word timing synthesized
 *  - tlyric   : translated lrc, merged by timestamp
 *  - romalrc  : romanized / kana pronunciation lrc, merged by timestamp
 */
object LyricParser {
    private val lrcTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val yrcLine = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val yrcWord = Regex("""\((\d+),(\d+),\d+\)([^(]*)""")

    fun parse(
        lrc: String?,
        yrc: String?,
        translation: String?,
        romanization: String? = null,
    ): Lyrics {
        val trans = parseLrc(translation).associate { it.first to it.second }
        val roma = parseLrc(romanization).associate { it.first to it.second }
        val yrcLines = parseYrc(yrc)
        if (yrcLines.isNotEmpty()) {
            return Lyrics(
                yrcLines.map {
                    it.copy(
                        translation = findTrack(trans, it.startMs),
                        romanization = findTrack(roma, it.startMs),
                    )
                },
                isWordLevel = true,
            )
        }
        val raw = parseLrc(lrc).filter { it.second.isNotBlank() }
        if (raw.isEmpty()) return Lyrics.EMPTY
        val lines = raw.mapIndexed { i, (start, text) ->
            val next = raw.getOrNull(i + 1)?.first ?: (start + 6000)
            val dur = (next - start).coerceIn(600, 12_000)
            LyricLine(
                startMs = start,
                durationMs = dur,
                text = text,
                words = synthesizeWords(text, start, dur),
                translation = findTrack(trans, start),
                romanization = findTrack(roma, start),
            )
        }
        return Lyrics(lines, isWordLevel = false)
    }

    private fun findTrack(map: Map<Long, String>, start: Long): String? {
        if (map.isEmpty()) return null
        map[start]?.let { return it.takeIf(String::isNotBlank) }
        // tolerate tiny timestamp drifts between lrc, tlyric and romalrc
        return map.entries.firstOrNull { kotlin.math.abs(it.key - start) < 160 }?.value?.takeIf(String::isNotBlank)
    }

    fun parseLrc(text: String?): List<Pair<Long, String>> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        text.lineSequence().forEach { line ->
            if (line.startsWith("{")) return@forEach // JSON credit lines
            val tags = lrcTag.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val content = line.substring(tags.last().range.last + 1).trim()
            tags.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val fracStr = m.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0L; 1 -> fracStr.toLong() * 100; 2 -> fracStr.toLong() * 10; else -> fracStr.take(3).toLong()
                }
                out += (min * 60_000 + sec * 1000 + frac) to content
            }
        }
        return out.sortedBy { it.first }
    }

    private fun parseYrc(text: String?): List<LyricLine> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val m = yrcLine.find(line.trim()) ?: return@mapNotNull null
            val start = m.groupValues[1].toLong()
            val dur = m.groupValues[2].toLong()
            val words = yrcWord.findAll(m.groupValues[3]).map {
                LyricWord(it.groupValues[1].toLong(), it.groupValues[2].toLong(), it.groupValues[3])
            }.filter { it.text.isNotEmpty() }.toList()
            if (words.isEmpty()) return@mapNotNull null
            LyricLine(start, dur, words.joinToString("") { it.text }, words, hasRealWordTiming = true)
        }.toList()
    }

    /**
     * Splits a line into "tokens" (one CJK char, or one latin word incl. trailing space) and
     * spreads the line duration across them, weighting longer tokens a bit more and leaving
     * a small tail so the last word holds like a real singer would.
     */
    fun synthesizeWords(text: String, start: Long, duration: Long): List<LyricWord> {
        val tokens = ArrayList<String>()
        val sb = StringBuilder()
        fun flush() { if (sb.isNotEmpty()) { tokens += sb.toString(); sb.clear() } }
        for (ch in text) {
            when {
                isCjk(ch) -> { flush(); tokens += ch.toString() }
                ch == ' ' -> { sb.append(ch); flush() }
                else -> sb.append(ch)
            }
        }
        flush()
        if (tokens.isEmpty()) return emptyList()
        val singing = (duration * 0.88).toLong().coerceAtMost(tokens.size * 700L).coerceAtLeast(300)
        val weights = tokens.map { 0.6 + it.trim().length.coerceAtMost(8) * 0.4 }
        val total = weights.sum()
        var t = start.toDouble()
        return tokens.mapIndexed { i, tok ->
            val d = singing * weights[i] / total
            LyricWord(t.toLong(), d.toLong().coerceAtLeast(40), tok).also { t += d }
        }
    }

    private fun isCjk(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            b == Character.UnicodeBlock.HIRAGANA || b == Character.UnicodeBlock.KATAKANA ||
            b == Character.UnicodeBlock.HANGUL_SYLLABLES ||
            b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            b == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
    }
}
