package app.gollokothon

import android.app.Application
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import com.materialkolor.ktx.themeColorOrNull
import androidx.lifecycle.viewModelScope
import app.gollokothon.data.CaptionProbe
import app.gollokothon.data.Channel
import app.gollokothon.data.Cue
import app.gollokothon.data.Episode
import app.gollokothon.data.Load
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.Series
import app.gollokothon.data.Stories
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
    val theme = g.settings.theme
    val artworkColors = g.settings.artworkColors
    fun setTheme(m: Int) = g.settings.setTheme(m)
    fun setArtworkColors(on: Boolean) = g.settings.setArtworkColors(on)
    val player = PlayerController(app, viewModelScope)

    private val _greeting = MutableStateFlow(app.gollokothon.ui.Greetings.pick())
    private var greetedAt = System.currentTimeMillis()
    /** Header line on both home screens; changes each time the app is opened (or after a long break). */
    val greeting: StateFlow<String> = _greeting.asStateFlow()
    fun refreshGreeting() {
        if (System.currentTimeMillis() - greetedAt > 20 * 60_000L) {
            _greeting.value = app.gollokothon.ui.Greetings.pick(); greetedAt = System.currentTimeMillis()
        }
    }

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

    // ---- artwork seed colours (for tinting) ----
    private val seedPrefs = app.getSharedPreferences("seeds", android.content.Context.MODE_PRIVATE)
    private val seedMem = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val NO_SEED = 0

    /** 0 = looked, nothing usable. */
    fun cachedSeed(key: String): Int? {
        val v = seedMem[key] ?: seedPrefs.takeIf { it.contains(key) }?.getInt(key, NO_SEED)?.also { seedMem[key] = it }
        return v?.takeIf { it != NO_SEED }
    }

    /** Dominant "theme colour" of the artwork, worked out once and remembered. */
    suspend fun seedFor(key: String, source: Any?): Int? {
        cachedSeed(key)?.let { return it }
        if (seedMem[key] == NO_SEED) return null
        val color = withContext(Dispatchers.IO) {
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp = when (source) {
                    is java.io.File -> android.graphics.BitmapFactory.decodeFile(source.path, opts)
                    is String -> {
                        val req = okhttp3.Request.Builder().url(source).build()
                        g.http.newCall(req).execute().use { r ->
                            val b = r.body.bytes()
                            android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, opts)
                        }
                    }
                    else -> null
                }
                bmp?.asImageBitmap()?.themeColorOrNull()?.toArgb()
            }.getOrNull()
        }
        val v = color ?: NO_SEED
        seedMem[key] = v; seedPrefs.edit().putInt(key, v).apply()
        return color
    }

    fun savedPosition(id: String): Long = player.saved(id)
    fun lastPlayed(id: String): Long = player.lastPlayed(id)

    /** If [videoId] belongs to a multi-part story of the (cached) playlist, that story's key. */
    fun storyKeyFor(playlistUrl: String, videoId: String): String? =
        YouTubeRepo.cachedVideos(playlistUrl)?.let(Stories::group)
            ?.filterIsInstance<Series>()?.firstOrNull { s -> s.parts.any { it.video.id == videoId } }?.key

    fun hasBundled(id: String) = g.bundled.has(id)

    fun setCompact(value: Boolean) = g.settings.setCompact(value)
    fun audioSize(e: Episode): Long = g.library.audioSize(e)
    fun downloadsBytes(): Long = g.library.totalBytes()

    fun download(v: VideoStub, playlist: PlaylistStub?) = g.downloads.start(v, playlist)
    fun downloadAll(list: List<VideoStub>, playlist: PlaylistStub?) = list.forEach { g.downloads.start(it, playlist) }

    fun thumb(e: Episode): Any? = g.library.thumbModel(e)

    // ---- in-app updates ----
    val update: StateFlow<app.gollokothon.data.UpdateState> = g.updater.state
    val currentVersion: String get() = g.updater.currentVersion
    private val _showUpdate = MutableStateFlow(false)
    /** The full-screen update card is up. */
    val showUpdate: StateFlow<Boolean> = _showUpdate.asStateFlow()
    private var checkedOnce = false

    /** [auto]: the check made when the app opens (once per launch; only pops the card up for a new version). */
    fun checkForUpdate(auto: Boolean) {
        if (auto) { if (checkedOnce) return; checkedOnce = true }
        viewModelScope.launch {
            g.updater.checkForUpdate()
            if (g.updater.state.value is app.gollokothon.data.UpdateState.Available) _showUpdate.value = true
        }
    }
    fun openUpdate() { _showUpdate.value = true }
    fun dismissUpdate() { _showUpdate.value = false }
    fun installUpdate(info: app.gollokothon.data.ReleaseInfo) = g.updater.install(info)
    fun canInstallUpdates() = g.updater.canInstall()
    fun resetUpdate() = g.updater.reset()

    fun isCompleted(id: String) = player.completed(id)

    /** Plays an episode; if it is part of a story, the downloaded parts become a queue. */
    fun play(id: String) {
        val all = library.value
        val e = all.firstOrNull { it.id == id } ?: return
        val byId = all.associateBy { it.id }
        val queue = e.playlistUrl?.let { url ->
            YouTubeRepo.cachedVideos(url)?.let(Stories::group)
                ?.filterIsInstance<Series>()?.firstOrNull { s -> s.parts.any { it.video.id == id } }
                ?.parts?.mapNotNull { byId[it.video.id] }
        }?.takeIf { it.size >= 2 } ?: listOf(e)
        player.playQueue(queue.map { it to g.library.audioFile(it) }, id)
    }

    /** Where an episode lives in the browse tree: channel, playlist and (if multi-part) story key. */
    fun locate(e: Episode): Triple<Channel, PlaylistStub, String?>? {
        val url = e.playlistUrl ?: return null
        for (ch in Channel.entries) {
            val list = (plFlows.getValue(ch).value as? Load.Ok)?.value ?: YouTubeRepo.cachedPlaylists(ch)
            val p = list?.firstOrNull { it.url == url } ?: continue
            return Triple(ch, p, storyKeyFor(url, e.id))
        }
        return null
    }

    fun deleteAllDownloads() {
        library.value.toList().forEach { delete(it) }
    }

    fun delete(e: Episode) {
        player.stopIfPlaying(e.id)
        g.library.delete(e.id)
    }
}
