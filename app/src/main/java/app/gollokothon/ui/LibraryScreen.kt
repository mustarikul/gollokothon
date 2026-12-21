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
    // Grouped by playlist; groups ordered by most recent download.
    val groups = remember(episodes) { episodes.groupBy { it.playlist ?: OTHER }.toList() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = { LargeTopAppBar(title = { Text("Library") }, scrollBehavior = scroll) },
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
                                    Text(fmtTime(e.durationSec * 1000))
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
