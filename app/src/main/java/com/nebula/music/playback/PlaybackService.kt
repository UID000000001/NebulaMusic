package com.nebula.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nebula.music.MainActivity
import com.nebula.music.NebulaApp
import com.nebula.music.audio.SpectrumAnalyzer
import com.nebula.music.data.netease.NeteaseApi
import java.io.IOException

/**
 * Background playback. Media items carry "ncm://song/{id}" URIs which are resolved to fresh
 * signed CDN URLs lazily at load time (they expire after ~20 min), then cached on disk.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as NebulaApp

        val tee = TeeAudioProcessor(SpectrumAnalyzer)
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(80_000)
            .setMaxPcmBufferDurationUs(160_000)
            .setPcmBufferMultiplicationFactor(2)
            .build()
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(tee))
                .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        }

        val http = OkHttpDataSource.Factory(app.api.http).setUserAgent(NeteaseApi.WEB_UA)
        val resolving = ResolvingDataSource.Factory(http) { spec ->
            if (spec.uri.scheme == SCHEME) {
                val id = spec.uri.lastPathSegment?.toLongOrNull() ?: throw IOException("bad id")
                val stream = runCatching { app.api.songStreamBlocking(id, app.settings.quality) }.getOrNull()
                    ?: throw IOException("暂无版权或需要 VIP")
                if (stream.isTrial) {
                    app.events.tryEmit("当前为 VIP 试听片段，登录黑胶 VIP 可听完整版")
                }
                spec.withUri(Uri.parse(stream.url))
            } else spec
        }
        val cached = CacheDataSource.Factory()
            .setCache(app.mediaCache)
            .setCacheKeyFactory { spec ->
                if (spec.uri.scheme == SCHEME) "${spec.uri}@${app.settings.quality}"
                else spec.key ?: spec.uri.toString()
            }
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cached))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            private var consecutiveErrors = 0
            override fun onPlayerError(error: PlaybackException) {
                app.events.tryEmit("无法播放：${error.cause?.message ?: error.errorCodeName}，已跳过")
                if (++consecutiveErrors < 5 && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem(); player.prepare(); player.play()
                }
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) consecutiveErrors = 0
            }
        })

        val activityIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .setCallback(object : MediaSession.Callback {
                // Items crossing the controller boundary lose their URI — rebuild it from the id.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { it.buildUpon().setUri(uriFor(it.mediaId)).build() }.toMutableList(),
                )
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    companion object {
        const val SCHEME = "ncm"
        fun uriFor(mediaId: String): Uri = Uri.parse("$SCHEME://song/$mediaId")
    }
}
