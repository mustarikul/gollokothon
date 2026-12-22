@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gollokothon.MainViewModel
import app.gollokothon.data.BundledCaptions
import app.gollokothon.data.DlState
import app.gollokothon.data.Episode
import app.gollokothon.data.PlaylistStub
import app.gollokothon.data.VideoStub

/** Snapshot of the state every row needs, collected once per screen instead of once per row. */
class RowEnv(
    val downloads: Map<String, DlState>,
    val library: Map<String, Episode>,
    val captions: Map<String, Boolean>,
    val playingId: String?,
    val isPlaying: Boolean,
    val compact: Boolean = false,
)

@Composable
private fun rowColors(): ListItemColors =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

private fun playLabel(durationSec: Long, savedMs: Long, finished: Boolean): String {
    if (finished) return "Played"
    val leftMin = ((durationSec * 1000 - savedMs) / 60_000).coerceAtLeast(1)
    val h = leftMin / 60; val m = leftMin % 60
    val t = if (h > 0) "${h}h ${m}m" else "$m min"
    return if (savedMs > 5_000) "$t left" else t
}

/** Resume position worth showing (ignores "just started" and "basically finished"). */
fun usableSaved(savedMs: Long, durationSec: Long): Long =
    if (savedMs > 5_000 && savedMs < durationSec * 1000 - 10_000) savedMs else 0L

private fun estimateBytes(durationSec: Long, compact: Boolean): Long = durationSec * if (compact) 8_750L else 16_000L

/**
 * The split time chip, shown for every episode. The accent fill grows from 0 to 100% as you listen and
 * ticks live while the episode is playing. Tap: play (downloaded) or download (not yet).
 */
@Composable
fun EpisodePlayButton(
    vm: MainViewModel, env: RowEnv, id: String, durationSec: Long, downloaded: Boolean,
    onPlay: (String) -> Unit, onDownload: () -> Unit,
) {
    val current = downloaded && env.playingId == id
    val totalMs = (durationSec * 1000).coerceAtLeast(1)
    val savedRaw = if (current) 0L else remember(id, env.playingId) { vm.savedPosition(id) }
    @Composable
    fun Chip(posMs: Long) {
        val finished = !current && posMs > 0 && posMs >= totalMs - 10_000
        val shown = if (finished) totalMs else posMs
        StateDisplayingToggleButton(
            state = (shown.toFloat() / totalMs).coerceIn(0f, 1f),
            minimumState = 0.03f,
            checked = current,
            onCheckedChange = { if (!downloaded) onDownload() else if (current) vm.player.toggle() else onPlay(id) },
        ) { tint ->
            Icon(
                when {
                    !downloaded -> Icons.Rounded.Download
                    current && env.isPlaying -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                null, tint = tint,
            )
            Spacer(Modifier.width(8.dp))
            Text(playLabel(durationSec, shown, finished), color = tint, style = MaterialTheme.typography.labelLarge)
        }
    }
    if (current) {
        val pos by vm.player.position.collectAsStateWithLifecycle()
        Chip(pos)
    } else Chip(savedRaw)
}

/**
 * One episode as a segmented list item. Downloaded episodes get the split play button, their file size
 * and a menu with "Delete download"; others get a download button.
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
    index: Int = 0,
    count: Int = 1,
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

    SegmentedListItem(
        modifier = if (count == 1) Modifier.clip(RoundedCornerShape(16.dp)) else Modifier,
        onClick = { if (ep != null) onPlay(ep.id) },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = rowColors(),
        overlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ccLabel != null) { CcBadge(ccLabel); Spacer(Modifier.width(8.dp)) }
                Text(listOfNotNull(tag, fmtTime(v.durationSec * 1000)).joinToString(" \u2022 "))
            }
        },
        supportingContent = when {
            dl?.error != null -> ({ Text("Failed: ${dl.error}", color = MaterialTheme.colorScheme.error) })
            dl != null -> ({ Text(dl.stage) })
            else -> null
        },
    ) {
        Column {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    title, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                Thumb(v.thumb, Modifier.size(48.dp), 16.dp)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpisodePlayButton(vm, env, v.id, v.durationSec, ep != null, onPlay) { vm.download(v, playlist) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ep != null) {
                        val size = remember(ep.id) { vm.audioSize(ep) }
                        SizePill(fmtSize(size))
                        androidx.compose.foundation.layout.Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Delete download") },
                                    onClick = { menu = false; vm.delete(ep) },
                                )
                            }
                        }
                    } else {
                        SizePill("~" + fmtSize(estimateBytes(v.durationSec, env.compact)))
                        Spacer(Modifier.width(8.dp))
                        DownloadButton(
                            downloaded = false, state = dl,
                            onDownload = { vm.download(v, playlist) }, onPlay = {},
                        )
                    }
                }
            }
        }
    }
}

/** An in-progress episode on Home. The card opens its playlist/story; only the time chip resumes playback. */
@Composable
fun ContinueRow(
    vm: MainViewModel, env: RowEnv, ep: Episode,
    onPlay: (String) -> Unit, onOpen: () -> Unit, index: Int, count: Int,
) {
    SegmentedListItem(
        modifier = if (count == 1) Modifier.clip(RoundedCornerShape(16.dp)) else Modifier,
        onClick = onOpen,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = rowColors(),
        overlineContent = { Text(ep.playlist ?: ep.channel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) {
        Column {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    ep.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                Thumb(vm.thumb(ep), Modifier.size(48.dp), 16.dp)
            }
            Spacer(Modifier.height(8.dp))
            EpisodePlayButton(vm, env, ep.id, ep.durationSec, true, onPlay) {}
        }
    }
}
