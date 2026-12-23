package app.gollokothon.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.gollokothon.data.Episode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class PlayerUi(
    val id: String? = null,
    val playing: Boolean = false,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val buffering: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrev: Boolean = false,
)

/** Thin wrapper over a MediaController bound to PlaybackService. Call from the main thread. */
class PlayerController(private val ctx: Context, scope: CoroutineScope) {
    private val prefs = ctx.getSharedPreferences("positions", Context.MODE_PRIVATE)
    private val donePrefs = ctx.getSharedPreferences("completed", Context.MODE_PRIVATE)
    private var trackedId: String? = null
    private val _rev = MutableStateFlow(0)
    /** Bumps whenever saved progress or completion changes, so lists can refresh their chips. */
    val revision: StateFlow<Int> = _rev.asStateFlow()
    private val lastPrefs = ctx.getSharedPreferences("lastplayed", Context.MODE_PRIVATE)
    private var mc: MediaController? = null
    private var pending: (() -> Unit)? = null

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()
    private val _pos = MutableStateFlow(0L)
    val position: StateFlow<Long> = _pos.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) trackedId?.let(::markCompleted)
            trackedId = mediaItem?.mediaId
        }

        override fun onEvents(player: Player, events: Player.Events) {
            sync(player)
            if (player.playbackState == Player.STATE_ENDED) {
                player.currentMediaItem?.mediaId?.let(::markCompleted)
            } else if (!player.isPlaying) save()
        }
    }

    init {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.getOrNull()?.let { c ->
                mc = c
                c.addListener(listener)
                sync(c)
                pending?.invoke()
                pending = null
            }
        }, ContextCompat.getMainExecutor(ctx))

        scope.launch {
            var tick = 0
            while (true) {
                delay(200)
                val c = mc ?: continue
                _pos.value = c.currentPosition
                if (c.isPlaying && ++tick % 25 == 0) save()
            }
        }
    }

    private fun sync(p: Player) {
        _ui.value = PlayerUi(
            id = p.currentMediaItem?.mediaId,
            playing = p.isPlaying,
            durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            speed = p.playbackParameters.speed,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            hasNext = p.hasNextMediaItem(),
            hasPrev = p.hasPreviousMediaItem(),
        )
        if (trackedId == null) trackedId = p.currentMediaItem?.mediaId
        _pos.value = p.currentPosition
    }

    private fun markCompleted(id: String) {
        donePrefs.edit().putBoolean(id, true).apply()
        prefs.edit().putLong(id, 0L).apply()
        lastPrefs.edit().putLong(id, System.currentTimeMillis()).apply()
        _rev.value++
    }

    private fun save() {
        val c = mc ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        val pos = c.currentPosition
        val dur = c.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        if (dur > 0 && pos >= dur - 10_000) { markCompleted(id); return }
        if (pos > 5_000 && donePrefs.getBoolean(id, false)) donePrefs.edit().putBoolean(id, false).apply()
        prefs.edit().putLong(id, pos).apply()
        lastPrefs.edit().putLong(id, System.currentTimeMillis()).apply()
        _rev.value++
    }

    private fun mediaItem(e: Episode, file: File): MediaItem {
        // Prefer the thumbnail saved next to the audio, so the notification/QS artwork works offline.
        val local = e.localThumb?.let { File(file.parentFile, it) }?.takeIf { it.exists() }
        val artwork = local?.let(Uri::fromFile) ?: e.thumb?.let(Uri::parse)
        return buildItem(e, file, artwork)
    }

    private fun buildItem(e: Episode, file: File, artwork: Uri?) = MediaItem.Builder()
        .setMediaId(e.id)
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(app.gollokothon.data.Stories.displayTitle(e.title))
                .setArtist(app.gollokothon.data.Stories.byline(e.title, e.playlist, e.channel))
                .setArtworkUri(artwork)
                .build()
        )
        .build()

    /**
     * Plays [startId] from [items]. Several items (the downloaded parts of one story) form a queue, so
     * playback moves on to the next part by itself and next/previous work from the player and notification.
     */
    fun playQueue(items: List<Pair<Episode, File>>, startId: String) {
        val go = {
            val c = mc!!
            if (c.currentMediaItem?.mediaId == startId) {
                if (!c.isPlaying) c.play()
            } else {
                save()
                val idx = items.indexOfFirst { it.first.id == startId }.coerceAtLeast(0)
                val e = items[idx].first
                val saved = prefs.getLong(e.id, 0L)
                val start = if (saved > 5_000 && saved < e.durationSec * 1000 - 10_000) saved else 0L
                if (donePrefs.getBoolean(e.id, false) && start == 0L) donePrefs.edit().putBoolean(e.id, false).apply()
                trackedId = e.id
                c.setMediaItems(items.map { mediaItem(it.first, it.second) }, idx, start)
                c.prepare()
                c.play()
                _rev.value++
                Unit
            }
        }
        if (mc != null) go() else pending = go
    }

    fun play(e: Episode, file: File) = playQueue(listOf(e to file), e.id)

    fun completed(id: String): Boolean = donePrefs.getBoolean(id, false)
    fun next() { mc?.seekToNextMediaItem() }
    fun previous() { mc?.seekToPreviousMediaItem() }

    /** Last saved resume position for an episode, in ms (0 if never played). */
    /** When an episode was last listened to (epoch ms, 0 = never). */
    fun lastPlayed(id: String): Long = lastPrefs.getLong(id, 0L)
    fun saved(id: String): Long = prefs.getLong(id, 0L)
    fun pause() { mc?.pause() }
    fun toggle() { mc?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seekTo(ms: Long) { mc?.seekTo(ms); _pos.value = ms }
    fun skip(deltaMs: Long) { mc?.let { seekTo((it.currentPosition + deltaMs).coerceAtLeast(0)) } }
    fun setSpeed(s: Float) { mc?.setPlaybackSpeed(s) }
    fun stopIfPlaying(id: String) {
        val c = mc ?: return
        if (c.currentMediaItem?.mediaId == id) { c.stop(); c.clearMediaItems() }
    }
}
