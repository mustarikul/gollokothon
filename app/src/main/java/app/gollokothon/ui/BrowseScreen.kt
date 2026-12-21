@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel
import app.gollokothon.data.Load
import app.gollokothon.data.PlaylistStub

@Composable
fun BrowseScreen(vm: MainViewModel, onOpen: (PlaylistStub) -> Unit) {
    val state by vm.playlists.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = { LargeTopAppBar(title = { Text("গল্পকথন") }, scrollBehavior = scroll) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val s = state) {
                Load.Loading -> LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                is Load.Err -> ErrorBox(s.message, vm::loadPlaylists)
                is Load.Ok -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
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
                                "${p.count} episodes", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistScreen(vm: MainViewModel, playlist: PlaylistStub, onBack: () -> Unit, onPlay: (String) -> Unit) {
    val state by vm.videos.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val captions by vm.captions.collectAsStateWithLifecycle()
    val have = library.map { it.id }.toSet()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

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
                    val ok = state as? Load.Ok
                    if (ok != null) IconButton(onClick = { vm.downloadAll(ok.value) }) {
                        Icon(Icons.Filled.DownloadForOffline, "Download all")
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val s = state) {
                Load.Loading -> LoadingIndicator(Modifier.align(Alignment.Center).size(64.dp))
                is Load.Err -> ErrorBox(s.message) { vm.openPlaylist(playlist) }
                is Load.Ok -> LazyColumn {
                    items(s.value, key = { it.id }) { v ->
                        val dl = downloads[v.id]
                        LaunchedEffect(v.id) { vm.probe(v) }
                        val hasCc = captions[v.id] ?: library.firstOrNull { it.id == v.id }?.hasCaptions
                        ListItem(
                            leadingContent = { Thumb(v.thumb, Modifier.size(width = 96.dp, height = 54.dp), 12.dp) },
                            headlineContent = { Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                val line = when {
                                    dl?.error != null -> "Failed: ${dl.error}"
                                    dl != null -> dl.stage
                                    else -> fmtTime(v.durationSec * 1000)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (hasCc == true && dl == null) { CcBadge(); Spacer(Modifier.width(8.dp)) }
                                    Text(line, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            },
                            trailingContent = {
                                DownloadButton(
                                    downloaded = v.id in have,
                                    state = dl,
                                    onDownload = { vm.download(v) },
                                    onPlay = { onPlay(v.id) },
                                )
                            },
                        )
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
