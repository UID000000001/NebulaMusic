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
