package com.nebula.music

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nebula.music.data.UserSession
import com.nebula.music.data.netease.CookieStore
import com.nebula.music.data.netease.NeteaseApi
import com.nebula.music.playback.PlayerController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** standard / higher / exhigh / lossless / hires */
    var quality: String
        get() = prefs.getString("quality", "exhigh")!!
        set(v) { prefs.edit { putString("quality", v) }; qualityFlow.value = v }
    val qualityFlow = MutableStateFlow(quality)

    /** 0: Halo+Particles, 1: Neon Bars, 2: Wave Ribbon, 3: Off */
    var visualizerStyle: Int
        get() = prefs.getInt("viz", 0)
        set(v) { prefs.edit { putInt("viz", v) }; visualizerStyleFlow.value = v }
    val visualizerStyleFlow = MutableStateFlow(visualizerStyle)

    /** Director stage key: vinyl / hologram / classic / beams / rain_fog / hanabi / clockwork / typography / blackhole */
    var stageMode: String
        get() = prefs.getString("stage_mode", "vinyl")!!
        set(v) { prefs.edit { putString("stage_mode", v) }; stageModeFlow.value = v }
    val stageModeFlow = MutableStateFlow(stageMode)

    /** Background shader key: fluid / dither / sora / monet / aurora / caustics */
    var backgroundMode: String
        get() = prefs.getString("bg_mode", "fluid")!!
        set(v) { prefs.edit { putString("bg_mode", v) }; backgroundModeFlow.value = v }
    val backgroundModeFlow = MutableStateFlow(backgroundMode)

    /** Global beat FX strength multiplier (0.0 .. 2.0, default 1.0) */
    var fxIntensity: Float
        get() = prefs.getFloat("fx_intensity", 1.0f)
        set(v) { val c = v.coerceIn(0f, 2f); prefs.edit { putFloat("fx_intensity", c) }; fxIntensityFlow.value = c }
    val fxIntensityFlow = MutableStateFlow(fxIntensity)

    var beatLensFx: Boolean
        get() = prefs.getBoolean("beat_lens_fx", true)
        set(v) { prefs.edit { putBoolean("beat_lens_fx", v) }; beatLensFxFlow.value = v }
    val beatLensFxFlow = MutableStateFlow(beatLensFx)

    var touchRippleFx: Boolean
        get() = prefs.getBoolean("touch_ripple_fx", true)
        set(v) { prefs.edit { putBoolean("touch_ripple_fx", v) }; touchRippleFxFlow.value = v }
    val touchRippleFxFlow = MutableStateFlow(touchRippleFx)

    var chorusOverdrive: Boolean
        get() = prefs.getBoolean("chorus_overdrive", true)
        set(v) { prefs.edit { putBoolean("chorus_overdrive", v) }; chorusOverdriveFlow.value = v }
    val chorusOverdriveFlow = MutableStateFlow(chorusOverdrive)

    /** 0: Translation, 1: Romanization, 2: Both, 3: Original only */
    var lyricSubMode: Int
        get() = prefs.getInt("lyric_sub_mode", 0)
        set(v) { prefs.edit { putInt("lyric_sub_mode", v) }; lyricSubModeFlow.value = v }
    val lyricSubModeFlow = MutableStateFlow(lyricSubMode)

    /** Real-time lyric sync offset in ms (-5000 .. +5000) */
    var lyricOffsetMs: Long
        get() = prefs.getLong("lyric_offset_ms", 0L)
        set(v) { val c = v.coerceIn(-5000L, 5000L); prefs.edit { putLong("lyric_offset_ms", c) }; lyricOffsetFlow.value = c }
    val lyricOffsetFlow = MutableStateFlow(lyricOffsetMs)

    /** Toggle visibility of the hot-search leaderboard on the Search screen. */
    var showHotSearch: Boolean
        get() = prefs.getBoolean("show_hot_search", true)
        set(v) { prefs.edit { putBoolean("show_hot_search", v) }; showHotSearchFlow.value = v }
    val showHotSearchFlow = MutableStateFlow(showHotSearch)

    private fun readSearchHistory(): List<String> =
        prefs.getString(KEY_SEARCH_HISTORY, "")
            .orEmpty()
            .split(HISTORY_SEP)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun writeSearchHistory(list: List<String>) {
        prefs.edit { putString(KEY_SEARCH_HISTORY, list.joinToString(HISTORY_SEP)) }
        searchHistoryFlow.value = list
    }

    val searchHistoryFlow = MutableStateFlow(readSearchHistory())

    fun addSearchHistory(keyword: String) {
        val sanitized = keyword.replace(HISTORY_SEP, " ")
        val updated = mergeSearchHistory(searchHistoryFlow.value, sanitized, MAX_SEARCH_HISTORY)
        if (updated != searchHistoryFlow.value) writeSearchHistory(updated)
    }

    fun removeSearchHistory(keyword: String) {
        val updated = searchHistoryFlow.value.filterNot { it.equals(keyword, ignoreCase = true) }
        if (updated.size != searchHistoryFlow.value.size) writeSearchHistory(updated)
    }

    fun clearSearchHistory() {
        if (searchHistoryFlow.value.isNotEmpty()) writeSearchHistory(emptyList())
    }

    companion object {
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val HISTORY_SEP = "\u001F"
        const val MAX_SEARCH_HISTORY = 16
    }
}

/** Pure helper: prepends trimmed [keyword], deduplicating case-insensitively and capping at [limit]. */
internal fun mergeSearchHistory(existing: List<String>, keyword: String, limit: Int = Settings.MAX_SEARCH_HISTORY): List<String> {
    val trimmed = keyword.trim()
    val cap = limit.coerceAtLeast(0)
    if (trimmed.isEmpty() || cap == 0) return existing.take(cap)
    return buildList(cap) {
        add(trimmed)
        for (item in existing) {
            if (size >= cap) break
            val clean = item.trim()
            if (clean.isNotEmpty() && !clean.equals(trimmed, ignoreCase = true)) {
                add(clean)
            }
        }
    }
}

class NebulaApp : Application(), ImageLoaderFactory {
    lateinit var cookies: CookieStore; private set
    lateinit var api: NeteaseApi; private set
    lateinit var settings: Settings; private set
    lateinit var session: UserSession; private set
    lateinit var player: PlayerController; private set

    /** One-shot UI messages (toasts/snackbars) from anywhere, incl. the playback service. */
    val events = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val mediaCache: SimpleCache by lazy {
        SimpleCache(
            File(cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(1024L * 1024 * 1024),
            StandaloneDatabaseProvider(this),
        )
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        cookies = CookieStore(this)
        api = NeteaseApi(cookies)
        settings = Settings(this)
        session = UserSession(api, cookies)
        player = PlayerController(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(api.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(256L * 1024 * 1024).build() }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: NebulaApp; private set
    }
}
