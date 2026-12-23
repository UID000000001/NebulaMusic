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

    var visualizerStyle: Int
        get() = prefs.getInt("viz", 0)
        set(v) { prefs.edit { putInt("viz", v) } }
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
