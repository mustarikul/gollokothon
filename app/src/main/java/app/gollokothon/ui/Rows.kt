@file:OptIn(ExperimentalFoundationApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gollokothon.MainViewModel
import app.gollokothon.data.BundledCaptions
import app.gollokothon.data.DlState
import app.gollokothon.data.Episode
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.VideoStub

/** Snapshot of the state every episode row needs, collected once per screen instead of once per row. */
class RowEnv(
    val downloads: Map<String, DlState>,
    val library: Map<String, Episode>,
    val captions: Map<String, Boolean>,
)

/**
 * One episode. Downloaded episodes show their size; long-press one to delete the download.
 * [title] is the headline (a cleaned story title, or "Part 3/13" inside a story).
 */
@Composable
fun EpisodeRow(
    vm: MainViewModel,
    env: RowEnv,
    v: VideoStub,
    title: String,
    tag: String?,
    playlist: PlaylistStub,
    onPlay: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dl = env.downloads[v.id]
    val ep = env.library[v.id]
    // "CC" = YouTube's Bengali captions, "AI CC" = generated captions shipped with the app.
    val ccLabel = when {
        ep != null -> if (!ep.hasCaptions) null else if (BundledCaptions.isAi(ep.captionLang)) "AI CC" else "CC"
        env.captions[v.id] == true -> "CC"
        vm.hasBundled(v.id) -> "AI CC"
        else -> null
    }
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = { if (ep != null) onPlay(ep.id) },
                onLongClick = { if (ep != null) menu = true },
            ),
            leadingContent = { Thumb(v.thumb, Modifier.size(width = 96.dp, height = 54.dp), 12.dp) },
            headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                val size = if (ep != null) remember(ep.id) { vm.audioSize(ep) } else 0L
                val line = buildString {
                    when {
                        dl?.error != null -> append("Failed: ${dl.error}")
                        dl != null -> append(dl.stage)
                        else -> {
                            if (tag != null) append(tag).append(" • ")
                            append(fmtTime(v.durationSec * 1000))
                            if (ep != null) append(" • ").append(fmtSize(size))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ccLabel != null && dl == null) { CcBadge(ccLabel); Spacer(Modifier.width(8.dp)) }
                    Text(line, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            },
            trailingContent = {
                DownloadButton(
                    downloaded = ep != null,
                    state = dl,
                    onDownload = { vm.download(v, playlist) },
                    onPlay = { onPlay(v.id) },
                )
            },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Delete download") },
                onClick = { menu = false; ep?.let(vm::delete) },
            )
        }
    }
}
