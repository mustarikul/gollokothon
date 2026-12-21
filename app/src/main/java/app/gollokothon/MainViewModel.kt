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
import kotlinx.coroutines.Dispatchers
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
    val player = PlayerController(app, viewModelScope)

    private val _playlists = MutableStateFlow<Load<List<PlaylistStub>>>(Load.Loading)
    val playlists: StateFlow<Load<List<PlaylistStub>>> = _playlists.asStateFlow()

    private val _videos = MutableStateFlow<Load<List<VideoStub>>>(Load.Loading)
    val videos: StateFlow<Load<List<VideoStub>>> = _videos.asStateFlow()

    private val _cues = MutableStateFlow<List<Cue>>(emptyList())
    val cues: StateFlow<List<Cue>> = _cues.asStateFlow()

    init {
        loadPlaylists()
        viewModelScope.launch {
            player.ui.map { it.id }.distinctUntilChanged().collect { id ->
                _cues.value = if (id == null) emptyList() else withContext(Dispatchers.IO) { g.library.cues(id) }
            }
        }
    }

    fun loadPlaylists() {
        _playlists.value = Load.Loading
        viewModelScope.launch {
            _playlists.value = runCatching { YouTubeRepo.playlists() }
                .fold({ Load.Ok(it) }, { Load.Err(it.message ?: it.javaClass.simpleName) })
        }
    }

    fun openPlaylist(p: PlaylistStub) {
        _videos.value = Load.Loading
        viewModelScope.launch {
            _videos.value = runCatching { YouTubeRepo.videos(p.url) }
                .fold({ Load.Ok(it) }, { Load.Err(it.message ?: it.javaClass.simpleName) })
        }
    }

    fun download(v: VideoStub) = g.downloads.start(v)
    fun downloadAll(list: List<VideoStub>) = list.forEach { g.downloads.start(it) }

    fun play(id: String) {
        val e = library.value.firstOrNull { it.id == id } ?: return
        player.play(e, g.library.audioFile(e))
    }

    fun delete(e: Episode) {
        player.stopIfPlaying(e.id)
        g.library.delete(e.id)
    }
}
