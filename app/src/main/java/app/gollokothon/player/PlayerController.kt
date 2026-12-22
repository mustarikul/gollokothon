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
)

/** Thin wrapper over a MediaController bound to PlaybackService. Call from the main thread. */
class PlayerController(private val ctx: Context, scope: CoroutineScope) {
    private val prefs = ctx.getSharedPreferences("positions", Context.MODE_PRIVATE)
    private val lastPrefs = ctx.getSharedPreferences("lastplayed", Context.MODE_PRIVATE)
    private var mc: MediaController? = null
    private var pending: (() -> Unit)? = null

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()
    private val _pos = MutableStateFlow(0L)
    val position: StateFlow<Long> = _pos.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player)
            if (!player.isPlaying) save()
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
        )
        _pos.value = p.currentPosition
    }

    private fun save() {
        val c = mc ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        prefs.edit().putLong(id, c.currentPosition).apply()
        lastPrefs.edit().putLong(id, System.currentTimeMillis()).apply()
    }

    fun play(e: Episode, file: File) {
        val go = {
            val c = mc!!
            if (c.currentMediaItem?.mediaId == e.id) {
                if (!c.isPlaying) c.play()
            } else {
                save()
                val item = MediaItem.Builder()
                    .setMediaId(e.id)
                    .setUri(Uri.fromFile(file))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(e.title)
                            .setArtist(e.channel)
                            .setArtworkUri(e.thumb?.let(Uri::parse))
                            .build()
                    )
                    .build()
                val saved = prefs.getLong(e.id, 0L)
                val start = if (saved > 5_000 && saved < e.durationSec * 1000 - 10_000) saved else 0L
                c.setMediaItem(item, start)
                c.prepare()
                c.play()
            }
        }
        if (mc != null) go() else pending = go
    }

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
