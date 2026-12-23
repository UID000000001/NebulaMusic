package com.nebula.music.data.model

data class Artist(val id: Long, val name: String)

data class Album(val id: Long, val name: String, val picUrl: String?)

data class Song(
    val id: Long,
    val name: String,
    val artists: List<Artist>,
    val album: Album,
    val durationMs: Long,
    /** 0/8 free, 1 vip, 4 paid album. */
    val fee: Int = 0,
    val alias: String? = null,
) {
    val artistText: String get() = artists.joinToString(" / ") { it.name }.ifBlank { "未知艺人" }
    val cover: String? get() = album.picUrl
    val isVip: Boolean get() = fee == 1 || fee == 4
}

data class Playlist(
    val id: Long,
    val name: String,
    val coverUrl: String?,
    val trackCount: Int = 0,
    val playCount: Long = 0,
    val creatorName: String? = null,
    val description: String? = null,
    val creatorId: Long = 0,
    val specialType: Int = 0,
)

data class UserProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String?,
    val backgroundUrl: String?,
    val signature: String?,
    val vipType: Int = 0,
)

/** Official NetEase chorus climax time window in milliseconds. */
data class ChorusRange(val startMs: Long, val endMs: Long) {
    fun contains(posMs: Long): Boolean = posMs in startMs..endMs
}

data class LyricWord(val startMs: Long, val durationMs: Long, val text: String)

data class LyricLine(
    val startMs: Long,
    val durationMs: Long,
    val text: String,
    val words: List<LyricWord>,
    val translation: String? = null,
    val romanization: String? = null,
    /** true when word timing came from the real yrc, false when synthesized. */
    val hasRealWordTiming: Boolean = false,
) {
    val endMs: Long get() = startMs + durationMs
}

data class Lyrics(val lines: List<LyricLine>, val isWordLevel: Boolean) {
    val hasTranslation: Boolean get() = lines.any { !it.translation.isNullOrBlank() }
    val hasRomanization: Boolean get() = lines.any { !it.romanization.isNullOrBlank() }

    companion object { val EMPTY = Lyrics(emptyList(), false) }
}
