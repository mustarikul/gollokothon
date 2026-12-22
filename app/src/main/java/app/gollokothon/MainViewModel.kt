package app.gollokothon

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gollokothon.data.CaptionProbe
import app.gollokothon.data.Channel
import app.gollokothon.data.Cue
import app.gollokothon.data.Episode
import app.gollokothon.data.Load
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.VideoStub
import app.gollokothon.data.YouTubeRepo
import app.gollokothon.data.friendlyError
import app.gollokothon.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Browsing is cache-first: lists come from disk, the network is only touched when there is no cache yet
 * or when the user pulls to refresh. A refresh replaces the cache (and the screen) only if YouTube's
 * answer actually differs from what is stored.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app as GApp

    val library = g.library.episodes
    val downloads = g.downloads.state
    val captions = g.captionIndex.map
    val compact = g.settings.compact
    val player = PlayerController(app, viewModelScope)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** One-off messages for the snackbar ("Updated", "Up to date", ...). */
    val events: SharedFlow<String> = _events.asSharedFlow()

    // ---- playlists, per channel -------------------------------------------------------------
    private val plFlows = Channel.entries.associateWith { MutableStateFlow<Load<List<PlaylistStub>>>(Load.Loading) }
    private val plRefreshing = Channel.entries.associateWith { MutableStateFlow(false) }
    private val plLoading = HashSet<Channel>()

    fun playlists(ch: Channel): StateFlow<Load<List<PlaylistStub>>> = plFlows.getValue(ch).asStateFlow()
    fun playlistsRefreshing(ch: Channel): StateFlow<Boolean> = plRefreshing.getValue(ch).asStateFlow()

    // ---- videos, per playlist ---------------------------------------------------------------
    private val vidFlows = HashMap<String, MutableStateFlow<Load<List<VideoStub>>>>()
    private val vidRefreshing = HashMap<String, MutableStateFlow<Boolean>>()
    private fun vidFlow(url: String) = vidFlows.getOrPut(url) { MutableStateFlow(Load.Loading) }
    private fun vidRefreshFlow(url: String) = vidRefreshing.getOrPut(url) { MutableStateFlow(false) }

    fun videos(url: String): StateFlow<Load<List<VideoStub>>> = vidFlow(url).asStateFlow()
    fun videosRefreshing(url: String): StateFlow<Boolean> = vidRefreshFlow(url).asStateFlow()

    private val _cues = MutableStateFlow<List<Cue>>(emptyList())
    val cues: StateFlow<List<Cue>> = _cues.asStateFlow()

    private var probeJob: Job? = null

    init {
        viewModelScope.launch {
            player.ui.map { it.id }.distinctUntilChanged().collect { id ->
                _cues.value = if (id == null) emptyList() else withContext(Dispatchers.IO) { g.library.cues(id) }
            }
        }
    }

    private fun same(a: List<PlaylistStub>, b: List<PlaylistStub>) =
        a.map { Triple(it.url, it.name, it.count) } == b.map { Triple(it.url, it.name, it.count) }

    private fun sameVideos(a: List<VideoStub>, b: List<VideoStub>) =
        a.map { it.id to it.title } == b.map { it.id to it.title }

    /** Shows the cached list; only goes to the network when nothing is cached yet (or after an error). */
    fun ensurePlaylists(ch: Channel) {
        val flow = plFlows.getValue(ch)
        if (flow.value is Load.Ok || !plLoading.add(ch)) return
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) { YouTubeRepo.cachedPlaylists(ch) }
                if (cached != null) { flow.value = Load.Ok(cached); return@launch }
                flow.value = Load.Loading
                val fresh = withContext(Dispatchers.IO) { YouTubeRepo.fetchPlaylists(ch) }
                withContext(Dispatchers.IO) { YouTubeRepo.savePlaylists(ch, fresh) }
                flow.value = Load.Ok(fresh)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                flow.value = Load.Err(friendlyError(t))
            } finally {
                plLoading.remove(ch)
            }
        }
    }

    /** Pull-to-refresh on a channel's home. Videos are re-fetched only for playlists that changed. */
    fun refreshPlaylists(ch: Channel) {
        val flow = plFlows.getValue(ch)
        val busy = plRefreshing.getValue(ch)
        if (busy.value) return
        if (flow.value !is Load.Ok) { flow.value = Load.Loading; ensurePlaylists(ch); return }
        busy.value = true
        viewModelScope.launch {
            try {
                val old = (flow.value as Load.Ok).value
                val fresh = withContext(Dispatchers.IO) { YouTubeRepo.fetchPlaylists(ch) }
                if (fresh.isEmpty() || same(old, fresh)) {
                    _events.tryEmit("Up to date")
                } else {
                    withContext(Dispatchers.IO) { YouTubeRepo.savePlaylists(ch, fresh) }
                    flow.value = Load.Ok(fresh)
                    val oldByUrl = old.associateBy { it.url }
                    for (p in fresh) {
                        val o = oldByUrl[p.url]
                        val cachedVids = withContext(Dispatchers.IO) { YouTubeRepo.cachedVideos(p.url) }
                        if (o != null && o.count != p.count && cachedVids != null) {
                            runCatching { syncVideos(p.url) }   // a failure keeps the old cache
                        }
                    }
                    _events.tryEmit("Updated")
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _events.tryEmit("Couldn't refresh: ${friendlyError(t)}")
            } finally {
                busy.value = false
            }
        }
    }

    /** Fetches a playlist; stores and publishes it only if it differs from the cache. Returns true if it did. */
    private suspend fun syncVideos(url: String): Boolean {
        val fresh = withContext(Dispatchers.IO) { YouTubeRepo.fetchVideos(url) }
        val old = withContext(Dispatchers.IO) { YouTubeRepo.cachedVideos(url) }
        if (fresh.isEmpty() && !old.isNullOrEmpty()) return false
        if (old != null && sameVideos(old, fresh)) return false
        withContext(Dispatchers.IO) { YouTubeRepo.saveVideos(url, fresh) }
        vidFlow(url).value = Load.Ok(fresh)
        return true
    }

    fun openPlaylist(p: PlaylistStub) {
        val flow = vidFlow(p.url)
        (flow.value as? Load.Ok)?.let { afterVideos(p, it.value); return }
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) { YouTubeRepo.cachedVideos(p.url) }
                if (cached != null) {
                    flow.value = Load.Ok(cached); afterVideos(p, cached)
                } else {
                    flow.value = Load.Loading
                    syncVideos(p.url)
                    (flow.value as? Load.Ok)?.let { afterVideos(p, it.value) }
                        ?: run { flow.value = Load.Ok(emptyList()) }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                flow.value = Load.Err(friendlyError(t))
            }
        }
    }

    /** Pull-to-refresh inside a playlist. */
    fun refreshPlaylist(p: PlaylistStub) {
        val busy = vidRefreshFlow(p.url)
        if (busy.value) return
        if (vidFlow(p.url).value !is Load.Ok) { openPlaylist(p); return }
        busy.value = true
        viewModelScope.launch {
            try {
                if (syncVideos(p.url)) {
                    (vidFlow(p.url).value as? Load.Ok)?.let { afterVideos(p, it.value) }
                    _events.tryEmit("Updated")
                } else _events.tryEmit("Up to date")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _events.tryEmit("Couldn't refresh: ${friendlyError(t)}")
            } finally {
                busy.value = false
            }
        }
    }

    private fun afterVideos(p: PlaylistStub, list: List<VideoStub>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { g.library.assignPlaylist(list.map { it.id }.toSet(), p.name, p.url) }
        }
        probePlaylist(list)
    }

    /**
     * Finds out which videos have Bengali captions so the list can show a CC badge before downloading.
     * Uses a light watch-page check, three at a time. Every result (yes or no) is stored permanently,
     * so a video is only ever checked once; inconclusive results aren't stored and are retried later.
     */
    private fun probePlaylist(list: List<VideoStub>) {
        probeJob?.cancel()
        probeJob = viewModelScope.launch(Dispatchers.IO) {
            val todo = list.filter { !g.captionIndex.has(it.id) }
            if (todo.isEmpty()) return@launch
            val gate = Semaphore(3)
            val unsure = AtomicInteger(0)
            coroutineScope {
                for (v in todo) launch {
                    gate.withPermit {
                        if (unsure.get() >= 4) return@withPermit   // looks blocked; stop hammering
                        val result = runCatching { CaptionProbe.check(g.http, v.id) }.getOrNull()
                        if (result == null) unsure.incrementAndGet() else g.captionIndex.set(v.id, result)
                    }
                }
            }
        }
    }

    fun savedPosition(id: String): Long = player.saved(id)

    fun hasBundled(id: String) = g.bundled.has(id)

    fun setCompact(value: Boolean) = g.settings.setCompact(value)
    fun audioSize(e: Episode): Long = g.library.audioSize(e)
    fun downloadsBytes(): Long = g.library.totalBytes()

    fun download(v: VideoStub, playlist: PlaylistStub?) = g.downloads.start(v, playlist)
    fun downloadAll(list: List<VideoStub>, playlist: PlaylistStub?) = list.forEach { g.downloads.start(it, playlist) }

    fun thumb(e: Episode): Any? = g.library.thumbModel(e)

    fun play(id: String) {
        val e = library.value.firstOrNull { it.id == id } ?: return
        player.play(e, g.library.audioFile(e))
    }

    fun delete(e: Episode) {
        player.stopIfPlaying(e.id)
        g.library.delete(e.id)
    }
}
