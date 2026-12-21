package app.gollokothon

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gollokothon.data.Cue
import app.gollokothon.data.Episode
import app.gollokothon.data.Load
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.VideoStub
import app.gollokothon.data.YouTubeRepo
import app.gollokothon.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import app.gollokothon.data.CaptionProbe
import app.gollokothon.data.friendlyError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app as GApp

    val library = g.library.episodes
    val downloads = g.downloads.state
    val captions = g.captionIndex.map
    val compact = g.settings.compact
    val player = PlayerController(app, viewModelScope)

    private val _playlists = MutableStateFlow<Load<List<PlaylistStub>>>(Load.Loading)
    val playlists: StateFlow<Load<List<PlaylistStub>>> = _playlists.asStateFlow()

    private val _videos = MutableStateFlow<Load<List<VideoStub>>>(Load.Loading)
    val videos: StateFlow<Load<List<VideoStub>>> = _videos.asStateFlow()

    private val _cues = MutableStateFlow<List<Cue>>(emptyList())
    val cues: StateFlow<List<Cue>> = _cues.asStateFlow()

    private var currentPlaylist: PlaylistStub? = null
    private var probeJob: Job? = null

    init {
        loadPlaylists()
        viewModelScope.launch {
            player.ui.map { it.id }.distinctUntilChanged().collect { id ->
                _cues.value = if (id == null) emptyList() else withContext(Dispatchers.IO) { g.library.cues(id) }
            }
        }
    }

    /** Shows the cached list instantly (works offline), then refreshes from YouTube. */
    fun loadPlaylists() {
        val cached = YouTubeRepo.cachedPlaylists()
        _playlists.value = cached?.let { Load.Ok(it) } ?: Load.Loading
        viewModelScope.launch {
            runCatching { YouTubeRepo.playlists() }.fold(
                { _playlists.value = Load.Ok(it); backfill(it) },
                {
                    if (cached == null) _playlists.value = Load.Err(friendlyError(it))
                    else backfill(cached)
                },
            )
        }
    }

    fun openPlaylist(p: PlaylistStub) {
        currentPlaylist = p
        val cached = YouTubeRepo.cachedVideos(p.url)
        _videos.value = cached?.let { Load.Ok(it) } ?: Load.Loading
        viewModelScope.launch {
            runCatching { YouTubeRepo.videos(p.url) }.fold(
                {
                    _videos.value = Load.Ok(it)
                    runCatching { g.library.assignPlaylist(it.map { v -> v.id }.toSet(), p.name, p.url) }
                    probePlaylist(it)
                },
                {
                    if (cached == null) _videos.value = Load.Err(friendlyError(it))
                    else probePlaylist(cached)
                },
            )
        }
    }

    /** Tags episodes downloaded before playlists were tracked, and warms the offline cache. */
    private fun backfill(list: List<PlaylistStub>) {
        viewModelScope.launch(Dispatchers.IO) {
            for (p in list) {
                if (g.library.episodes.value.none { it.playlist == null }) break
                val vids = runCatching { YouTubeRepo.videos(p.url) }.getOrNull() ?: continue
                runCatching { g.library.assignPlaylist(vids.map { it.id }.toSet(), p.name, p.url) }
            }
        }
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

    fun setCompact(value: Boolean) = g.settings.setCompact(value)
    fun audioSize(e: Episode): Long = g.library.audioSize(e)
    fun downloadsBytes(): Long = g.library.totalBytes()

    fun download(v: VideoStub) = g.downloads.start(v, currentPlaylist)
    fun downloadAll(list: List<VideoStub>) = list.forEach { g.downloads.start(it, currentPlaylist) }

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
