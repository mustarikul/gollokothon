@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel

private const val OTHER = "Other"

@Composable
fun LibraryScreen(vm: MainViewModel, onPlay: (String) -> Unit) {
    val episodes by vm.library.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showStorage by remember { mutableStateOf(false) }
    if (showStorage) StorageDialog(vm, episodes.size) { showStorage = false }
    // Grouped by playlist; groups ordered by most recent download.
    val groups = remember(episodes) { episodes.groupBy { it.playlist ?: OTHER }.toList() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text("Library") },
                actions = { IconButton(onClick = { showStorage = true }) { Icon(Icons.Filled.Storage, "Storage") } },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (episodes.isEmpty()) {
                Text(
                    "Nothing downloaded yet.\nOpen a playlist in Browse and tap the download button.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            } else LazyColumn {
                groups.forEach { (name, list) ->
                    item(key = "header-$name") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                name, style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${list.size}", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(list, key = { it.id }) { e ->
                        ListItem(
                            modifier = Modifier.clickable { onPlay(e.id) },
                            leadingContent = { Thumb(vm.thumb(e), Modifier.size(width = 96.dp, height = 54.dp), 12.dp) },
                            headlineContent = { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (e.hasCaptions) { CcBadge(); Spacer(Modifier.width(8.dp)) }
                                    val mb = remember(e.id) { vm.audioSize(e) / 1_000_000 }
                                    Text("${fmtTime(e.durationSec * 1000)} • $mb MB")
                                }
                            },
                            trailingContent = {
                                IconButton(onClick = { vm.delete(e) }) { Icon(Icons.Filled.Delete, "Delete") }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)

@Composable
private fun StorageDialog(vm: MainViewModel, episodeCount: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val loader = remember { SingletonImageLoader.get(ctx) }
    val compact by vm.compact.collectAsStateWithLifecycle()
    var downloads by remember { mutableLongStateOf(vm.downloadsBytes()) }
    var cache by remember { mutableLongStateOf(loader.diskCache?.size ?: 0L) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text("Downloaded episodes: ${mb(downloads)}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "$episodeCount episodes. This is audio only (plus captions and one small thumbnail each). " +
                        "No video is ever downloaded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Image cache: ${mb(cache)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = {
                        loader.diskCache?.clear(); loader.memoryCache?.clear()
                        cache = loader.diskCache?.size ?: 0L
                    }) { Text("Clear") }
                }
                Text(
                    "Audio quality for new downloads",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
                Row {
                    FilterChip(selected = !compact, onClick = { vm.setCompact(false) }, label = { Text("Best") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = compact, onClick = { vm.setCompact(true) }, label = { Text("Compact") })
                }
                Text(
                    if (compact) "Opus around 70 kbps: roughly half the size, still clear for speech."
                    else "YouTube's highest audio quality, about 128 kbps AAC (roughly 1 MB per minute).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
