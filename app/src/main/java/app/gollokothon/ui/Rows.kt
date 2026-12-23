@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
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
    val rev: Int = 0,
)

@Composable
private fun rowColors(): ListItemColors =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

private fun playLabel(durationSec: Long, savedMs: Long): String {
    val leftMin = ((durationSec * 1000 - savedMs) / 60_000).coerceAtLeast(1)
    val h = leftMin / 60; val m = leftMin % 60
    val t = if (h > 0) "${h}h ${m}m" else "$m min"
    return if (savedMs > 5_000) "$t left" else t
}

/** Resume position worth showing (ignores "just started" and "basically finished"). */
fun usableSaved(savedMs: Long, durationSec: Long): Long =
    if (savedMs > 5_000 && savedMs < durationSec * 1000 - 10_000) savedMs else 0L

private fun estimateBytes(durationSec: Long, compact: Boolean): Long = durationSec * if (compact) 8_750L else 16_000L

/** Rectangular (16:9) artwork, like the episode thumbnails themselves. */
@Composable
fun WideThumb(model: Any?, modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp = 88.dp) {
    Thumb(model, modifier.width(width).aspectRatio(16f / 9f), 12.dp)
}

/**
 * The split time chip, shown for every episode:
 *  - downloaded: play icon + "12 min left", the fill grows 0→100% as you listen (live while playing);
 *  - finished: a full chip that says "Completed" (remembered);
 *  - not downloaded: same chip with a play icon; tapping it downloads the episode, and it turns into
 *    a progress indicator while it downloads.
 */
@Composable
fun EpisodePlayButton(
    vm: MainViewModel, env: RowEnv, id: String, durationSec: Long, downloaded: Boolean,
    dl: DlState? = null, onPlay: (String) -> Unit, onDownload: () -> Unit,
) {
    val haptics = rememberHaptics()
    val current = downloaded && env.playingId == id
    val totalMs = (durationSec * 1000).coerceAtLeast(1)

    if (!downloaded && dl != null && dl.error == null) {
        Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            val p = dl.progress
            if (p == null) CircularWavyProgressIndicator(Modifier.size(32.dp))
            else CircularWavyProgressIndicator(progress = { p }, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Text(dl.stage, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        return
    }

    val completed = downloaded && !(current && env.isPlaying) && remember(id, env.rev, env.playingId, env.isPlaying) { vm.isCompleted(id) }
    val savedRaw = if (current || !downloaded) 0L else remember(id, env.playingId, env.rev) { vm.savedPosition(id) }

    @Composable
    fun Chip(posMs: Long) {
        val shown = if (completed) totalMs else posMs
        StateDisplayingToggleButton(
            state = (shown.toFloat() / totalMs).coerceIn(0f, 1f),
            minimumState = 0.03f,
            checked = current,
            onCheckedChange = {
                haptics.tap()
                when {
                    !downloaded -> onDownload()
                    current -> vm.player.toggle()
                    else -> onPlay(id)
                }
            },
        ) { tint ->
            Icon(
                when {
                    completed -> Icons.Rounded.Check
                    dl?.error != null -> Icons.Rounded.Refresh
                    current && env.isPlaying -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                null, tint = tint,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    completed -> "Completed"
                    dl?.error != null -> "Retry"
                    else -> playLabel(durationSec, posMs)
                },
                color = tint, style = MaterialTheme.typography.labelLarge,
            )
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
        supportingContent = if (dl?.error != null) ({ Text("Failed: ${dl.error}", color = MaterialTheme.colorScheme.error) }) else null,
    ) {
        Column {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    title, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                WideThumb(v.thumb)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpisodePlayButton(vm, env, v.id, v.durationSec, ep != null, dl, onPlay) { vm.download(v, playlist) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ep != null) {
                        val size = remember(ep.id) { vm.audioSize(ep) }
                        val haptics = rememberHaptics()
                        DeleteChip { haptics.tap(); vm.delete(ep) }
                        Spacer(Modifier.width(8.dp))
                        SizePill(fmtSize(size))
                    } else {
                        SizePill("~" + fmtSize(estimateBytes(v.durationSec, env.compact)))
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
        overlineContent = { Text(app.gollokothon.data.Stories.byline(ep.title, ep.playlist, ep.channel), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) {
        Column {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    app.gollokothon.data.Stories.displayTitle(ep.title), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                WideThumb(vm.thumb(ep))
            }
            Spacer(Modifier.height(8.dp))
            EpisodePlayButton(vm, env, ep.id, ep.durationSec, true, null, onPlay) {}
        }
    }
}

/** Small rounded bin chip, shown left of the size chip once an episode is downloaded. */
@Composable
fun DeleteChip(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.height(36.dp).width(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Delete, "Delete download", Modifier.size(20.dp)) }
    }
}
