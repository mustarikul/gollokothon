@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
    val pui by vm.player.ui.collectAsStateWithLifecycle()
    val compact by vm.compact.collectAsStateWithLifecycle()
    val rev by vm.player.revision.collectAsStateWithLifecycle()
    return RowEnv(downloads, remember(library) { library.associateBy { it.id } }, captions, pui.id, pui.playing, compact, rev)
}

/** Layer 1: a channel's playlists (writers / topics / series), plus what you were in the middle of. */
@Composable
fun HomeScreen(
    vm: MainViewModel, channel: Channel, gridState: LazyGridState, onPlay: (String) -> Unit,
    onOpen: (PlaylistStub) -> Unit, onOpenEpisode: (PlaylistStub, String?) -> Unit,
) {
    LaunchedEffect(channel) { vm.ensurePlaylists(channel) }
    val state by vm.playlists(channel).collectAsStateWithLifecycle()
    val refreshing by vm.playlistsRefreshing(channel).collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val env = rowEnv(vm)
    val haptics = rememberHaptics()
    var showStorage by remember { mutableStateOf(false) }
    if (showStorage) SettingsDialog(vm) { showStorage = false }
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            CenterAlignedTopAppBar(
                scrollBehavior = scroll,
                title = { Text(vm.greeting.collectAsStateWithLifecycle().value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    FilledIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        onClick = { haptics.tap(); showStorage = true },
                    ) { Icon(Icons.Rounded.Settings, "Settings") }
                },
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
                    ContainedLoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                }
                is Load.Err -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ErrorBox(s.message) { vm.refreshPlaylists(channel) }
                }
                is Load.Ok -> {
                    val sorted = remember(s.value) { Stories.sortedByName(s.value) { it.name } }
                    val urls = remember(s.value) { s.value.map { it.url }.toSet() }
                    // Episodes of this channel that are part-way through (resume position saved).
                    val inProgress = remember(library, urls, env.playingId) {
                        library.filter {
                            it.playlistUrl in urls &&
                                (it.id == env.playingId || usableSaved(vm.savedPosition(it.id), it.durationSec) > 0)
                        }.sortedByDescending { vm.lastPlayed(it.id) }.take(3)
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (inProgress.isNotEmpty()) item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                SectionTitle("Continue listening")
                                val shown = inProgress
                                Column(
                                    Modifier.padding(horizontal = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                                ) {
                                    shown.forEachIndexed { i, ep ->
                                        ContinueRow(
                                            vm, env, ep, onPlay,
                                            onOpen = {
                                                s.value.firstOrNull { it.url == ep.playlistUrl }
                                                    ?.let { p -> onOpenEpisode(p, vm.storyKeyFor(p.url, ep.id)) }
                                            },
                                            i, shown.size,
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "playlists", span = { GridItemSpan(maxLineSpan) }) {
                            SectionTitle(if (channel == Channel.LONG) "Writers & series" else "Playlists")
                        }
                        items(sorted, key = { it.url }) { p ->
                            Column(
                                Modifier.clip(RoundedCornerShape(16.dp)).clickable { onOpen(p) }.padding(8.dp)
                            ) {
                                Thumb(p.thumb, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 16.dp)
                                Text(
                                    p.name, style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                if (p.count > 0) Text(
                                    "${p.count} videos", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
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
    listState: LazyListState,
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
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (ok != null) DownloadAllPill { vm.downloadAll(ok.value, playlist) }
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
          // The collapsing app bar must sit *inside* the pull-to-refresh box, so that expanding the bar
          // wins over starting a refresh when you scroll back up.
          Box(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
            when (val s = state) {
                Load.Loading -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ContainedLoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                }
                is Load.Err -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ErrorBox(s.message) { vm.openPlaylist(playlist) }
                }
                is Load.Ok -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    itemsIndexed(items, key = { _, it -> it.key }) { i, item ->
                        StoryRow(vm, env, item, playlist, onOpenStory, onPlay, i, items.size)
                    }
                }
            }
          }
        }
    }
}

@Composable
private fun StoryRow(
    vm: MainViewModel, env: RowEnv, item: StoryItem, playlist: PlaylistStub,
    onOpenStory: (String) -> Unit, onPlay: (String) -> Unit, index: Int, count: Int,
) {
    when (item) {
        is Single -> EpisodeRow(vm, env, item.video, item.title, item.partTag, playlist, onPlay, index, count)
        is Series -> {
            val have = item.parts.count { it.video.id in env.library }
            val totalMin = (item.parts.sumOf { it.video.durationSec } / 60).toInt()
            val total = item.parts.maxOf { it.total ?: 0 }.coerceAtLeast(item.parts.size)
            val partsText = if (total > item.parts.size) "${Stories.bn(item.parts.size)} পর্ব (মোট ${Stories.bn(total)})" else "${Stories.bn(item.parts.size)} পর্ব"
            SegmentedListItem(
                modifier = if (count == 1) Modifier.clip(RoundedCornerShape(16.dp)) else Modifier,
                onClick = { onOpenStory(item.key) },
                shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                overlineContent = { Text("$partsText \u2022 ${Stories.bn(totalMin)} মিনিট") },
                supportingContent = if (have > 0) ({ Text("${Stories.bn(have)}টি ডাউনলোড করা") }) else null,
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f),
                    )
                    WideThumb(item.parts.first().video.thumb)
                }
            }
        }
    }
}

/** Layer 3: the parts of one story. */
@Composable
fun StoryScreen(
    vm: MainViewModel,
    playlist: PlaylistStub,
    storyKey: String,
    listState: LazyListState,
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
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(series?.title ?: "", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (series != null) DownloadAllPill { vm.downloadAll(series.parts.map { it.video }, playlist) }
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
            val parts = series?.parts ?: emptyList()
            Box(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(parts, key = { _, it -> it.video.id }) { i, part ->
                    EpisodeRow(vm, env, part.video, part.label, null, playlist, onPlay, i, parts.size)
                }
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


/** "Download All" as a tonal pill with an icon. */
@Composable
private fun DownloadAllPill(onClick: () -> Unit) {
    val haptics = rememberHaptics()
    FilledTonalButton(
        onClick = { haptics.tap(); onClick() },
        modifier = Modifier.padding(end = 8.dp),
        shape = CircleShape,
    ) {
        Icon(Icons.Filled.DownloadForOffline, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Download All")
    }
}
