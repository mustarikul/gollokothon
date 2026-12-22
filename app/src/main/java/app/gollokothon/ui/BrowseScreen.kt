@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel
import app.gollokothon.data.Channel
import app.gollokothon.data.Load
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.Series
import app.gollokothon.data.Single
import app.gollokothon.data.Stories
import app.gollokothon.data.StoryItem
import app.gollokothon.data.VideoStub

@Composable
private fun rowEnv(vm: MainViewModel): RowEnv {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val captions by vm.captions.collectAsStateWithLifecycle()
    return RowEnv(downloads, remember(library) { library.associateBy { it.id } }, captions)
}

/** Layer 1: a channel's playlists (writers / topics / series). */
@Composable
fun HomeScreen(vm: MainViewModel, channel: Channel, onOpen: (PlaylistStub) -> Unit) {
    LaunchedEffect(channel) { vm.ensurePlaylists(channel) }
    val state by vm.playlists(channel).collectAsStateWithLifecycle()
    val refreshing by vm.playlistsRefreshing(channel).collectAsStateWithLifecycle()
    var showStorage by remember { mutableStateOf(false) }
    if (showStorage) StorageDialog(vm) { showStorage = false }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(channel.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                actions = { IconButton(onClick = { showStorage = true }) { Icon(Icons.Filled.Storage, "Storage") } },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        ExpressivePullToRefresh(
            refreshing = refreshing,
            onRefresh = { vm.refreshPlaylists(channel) },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            when (val s = state) {
                Load.Loading -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                }
                is Load.Err -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ErrorBox(s.message) { vm.refreshPlaylists(channel) }
                }
                is Load.Ok -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(s.value, key = { it.url }) { p ->
                        Column(Modifier.clickable { onOpen(p) }) {
                            Thumb(p.thumb, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 28.dp)
                            Text(
                                p.name, style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            if (p.count > 0) Text(
                                "${p.count} videos", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Layer 2: one playlist. Multi-part stories collapse into a single row that opens layer 3. */
@Composable
fun PlaylistScreen(
    vm: MainViewModel,
    playlist: PlaylistStub,
    onBack: () -> Unit,
    onOpenStory: (String) -> Unit,
    onPlay: (String) -> Unit,
) {
    LaunchedEffect(playlist.url) { vm.openPlaylist(playlist) }
    val state by vm.videos(playlist.url).collectAsStateWithLifecycle()
    val refreshing by vm.videosRefreshing(playlist.url).collectAsStateWithLifecycle()
    val env = rowEnv(vm)
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val ok = state as? Load.Ok
    val items = remember(ok?.value) { ok?.value?.let(Stories::group) ?: emptyList() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (ok != null) IconButton(onClick = { vm.downloadAll(ok.value, playlist) }) {
                        Icon(Icons.Filled.DownloadForOffline, "Download all")
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        ExpressivePullToRefresh(
            refreshing = refreshing,
            onRefresh = { vm.refreshPlaylist(playlist) },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            when (val s = state) {
                Load.Loading -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                }
                is Load.Err -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ErrorBox(s.message) { vm.openPlaylist(playlist) }
                }
                is Load.Ok -> LazyColumn(Modifier.fillMaxSize()) {
                    items(items, key = { it.key }) { item -> StoryRow(vm, env, item, playlist, onOpenStory, onPlay) }
                }
            }
        }
    }
}

@Composable
private fun StoryRow(
    vm: MainViewModel, env: RowEnv, item: StoryItem, playlist: PlaylistStub,
    onOpenStory: (String) -> Unit, onPlay: (String) -> Unit,
) {
    when (item) {
        is Single -> EpisodeRow(vm, env, item.video, item.title, item.partTag, playlist, onPlay)
        is Series -> {
            val have = item.parts.count { it.video.id in env.library }
            val totalMin = item.parts.sumOf { it.video.durationSec } / 60
            ListItem(
                modifier = Modifier.clickable { onOpenStory(item.key) },
                leadingContent = { Thumb(item.parts.first().video.thumb, Modifier.size(width = 96.dp, height = 54.dp), 12.dp) },
                headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    val total = item.parts.maxOf { it.total ?: 0 }.coerceAtLeast(item.parts.size)
                    val partsText = if (total > item.parts.size) "${item.parts.size} of $total parts" else "${item.parts.size} parts"
                    Text(
                        buildString {
                            append(partsText).append(" • ").append(totalMin).append(" min")
                            if (have > 0) append(" • ").append(have).append(" downloaded")
                        },
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
        }
    }
}

/** Layer 3: the parts of one story. */
@Composable
fun StoryScreen(
    vm: MainViewModel,
    playlist: PlaylistStub,
    storyKey: String,
    onBack: () -> Unit,
    onPlay: (String) -> Unit,
) {
    val state by vm.videos(playlist.url).collectAsStateWithLifecycle()
    val refreshing by vm.videosRefreshing(playlist.url).collectAsStateWithLifecycle()
    val env = rowEnv(vm)
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val series = remember(state) {
        (state as? Load.Ok)?.value?.let(Stories::group)?.filterIsInstance<Series>()?.firstOrNull { it.key == storyKey }
    }
    // The story vanished from the list (e.g. after a refresh): step back out.
    LaunchedEffect(series == null && state is Load.Ok) { if (series == null && state is Load.Ok) onBack() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(series?.title ?: "", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (series != null) IconButton(onClick = {
                        vm.downloadAll(series.parts.map { it.video }, playlist)
                    }) { Icon(Icons.Filled.DownloadForOffline, "Download all parts") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        ExpressivePullToRefresh(
            refreshing = refreshing,
            onRefresh = { vm.refreshPlaylist(playlist) },
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(series?.parts ?: emptyList(), key = { it.video.id }) { part ->
                    EpisodeRow(vm, env, part.video, part.label, null, playlist, onPlay)
                }
            }
        }
    }
}

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Couldn't load", style = MaterialTheme.typography.titleMedium)
        Text(
            message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Button(onClick = onRetry) { Text("Try again") }
    }
}
