package com.nebula.music.playback

import android.content.ComponentName
import android.net.Uri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nebula.music.NebulaApp
import com.nebula.music.data.model.Album
import com.nebula.music.data.model.Artist
import com.nebula.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class PlayerUiState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val repeatMode: Int = Player.REPEAT_MODE_ALL,
    val shuffle: Boolean = false,
)

/** UI-side facade over a MediaController connected to [PlaybackService]. */
class PlayerController(private val app: NebulaApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private val songs = ConcurrentHashMap<Long, Song>()
    private val pending = ArrayList<(MediaController) -> Unit>()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** Cheap, call from frame loops. */
    val positionMs: Long get() = controller?.currentPosition ?: 0L

    fun connect() {
        if (controller != null) return
        scope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().await()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            })
            if (c.mediaItemCount == 0) c.repeatMode = Player.REPEAT_MODE_ALL
            sync()
            pending.forEach { it(c) }; pending.clear()
            // duration often arrives late for progressive streams
            while (isActive) { delay(500); if (_state.value.durationMs <= 0 && c.duration > 0) sync() }
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let(block) ?: run { pending += block; connect() }
    }

    private fun sync() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).map { songFor(c.getMediaItemAt(it)) }
        val idx = c.currentMediaItemIndex
        _state.value = PlayerUiState(
            song = queue.getOrNull(idx),
            isPlaying = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING),
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            durationMs = c.duration.takeIf { it > 0 } ?: queue.getOrNull(idx)?.durationMs ?: 0,
            queue = queue,
            index = idx,
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
        )
    }

    private fun songFor(item: MediaItem): Song {
        val id = item.mediaId.toLongOrNull() ?: 0L
        songs[id]?.let { return it }
        val md = item.mediaMetadata
        return Song(
            id = id,
            name = md.title?.toString() ?: "",
            artists = listOf(Artist(0, md.artist?.toString() ?: "")),
            album = Album(0, md.albumTitle?.toString() ?: "", md.artworkUri?.toString()?.substringBefore("?param")),
            durationMs = md.extras?.getLong("dur") ?: 0,
        ).also { songs[id] = it }
    }

    private fun Song.toMediaItem(): MediaItem {
        songs[id] = this
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(PlaybackService.uriFor(id.toString()))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(name)
                    .setArtist(artistText)
                    .setAlbumTitle(album.name)
                    .setArtworkUri(cover?.let { Uri.parse("$it?param=600y600") })
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setExtras(bundleOf("dur" to durationMs))
                    .build(),
            ).build()
    }

    fun playList(list: List<Song>, start: Int = 0) = withController { c ->
        if (list.isEmpty()) return@withController
        c.setMediaItems(list.map { it.toMediaItem() }, start.coerceIn(0, list.lastIndex), 0)
        c.prepare(); c.play()
    }

    fun playSong(song: Song) = withController { c ->
        val existing = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == song.id.toString() }
        if (existing != null) c.seekTo(existing, 0)
        else {
            val at = if (c.mediaItemCount == 0) 0 else c.currentMediaItemIndex + 1
            c.addMediaItem(at, song.toMediaItem()); c.seekTo(at, 0)
        }
        c.prepare(); c.play()
    }

    fun playNext(song: Song) = withController { c ->
        val at = if (c.mediaItemCount == 0) 0 else c.currentMediaItemIndex + 1
        c.addMediaItem(at, song.toMediaItem())
        if (c.mediaItemCount == 1) { c.prepare(); c.play() }
    }

    fun toggle() = withController { c ->
        if (c.isPlaying) c.pause() else { if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play() }
    }
    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { c -> if (c.currentPosition > 4000) c.seekTo(0) else c.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { it.seekTo(index, 0); it.play() }
    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }
    fun moveItem(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }

    fun cycleMode() = withController { c ->
        val (nextRepeat, nextShuffle) = nextPlayMode(c.repeatMode, c.shuffleModeEnabled)
        c.repeatMode = nextRepeat
        c.shuffleModeEnabled = nextShuffle
    }
}

/** Play mode cycle order: list loop → single loop → shuffle → list loop. */
fun nextPlayMode(repeatMode: Int, shuffle: Boolean): Pair<Int, Boolean> = when {
    shuffle -> Player.REPEAT_MODE_ALL to false
    repeatMode == Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL to true
    else -> Player.REPEAT_MODE_ONE to false
}
