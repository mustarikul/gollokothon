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
import app.gollokothon.data.pickBengali
import app.gollokothon.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo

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
                    if (cached == null) _playlists.value = Load.Err(it.message ?: it.javaClass.simpleName)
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
                    if (cached == null) _videos.value = Load.Err(it.message ?: it.javaClass.simpleName)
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
     * One lookup at a time, with a pause between, and paused while downloads run: each lookup is a
     * heavy YouTube request, and doing many at once is slow, memory-hungry and can get us rate-limited.
     * Results are remembered, so each video is only ever checked once.
     */
    private fun probePlaylist(list: List<VideoStub>) {
        probeJob?.cancel()
        probeJob = viewModelScope.launch(Dispatchers.IO) {
            var failures = 0
            for (v in list) {
                if (g.captionIndex.has(v.id)) continue
                while (g.downloads.busy()) delay(3000)
                try {
                    val info = StreamInfo.getInfo(ServiceList.YouTube, v.url)
                    g.captionIndex.set(v.id, pickBengali(info.subtitles) != null)
                    failures = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (++failures >= 3) break   // probably rate-limited; try again next time
                }
                delay(700)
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
