@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.rounded.DoubleArrow
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gollokothon.data.DlState
import coil3.compose.AsyncImage

@Composable
fun Thumb(url: Any?, modifier: Modifier = Modifier, corner: Dp = 20.dp) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** One button, four states: download / wavy progress / retry / play. */
@Composable
fun DownloadButton(
    downloaded: Boolean,
    state: DlState?,
    onDownload: () -> Unit,
    onPlay: () -> Unit,
) {
    when {
        downloaded -> FilledTonalIconButton(onClick = onPlay) {
            Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
        }
        state?.error != null -> FilledTonalIconButton(onClick = onDownload) {
            Icon(Icons.Filled.Refresh, contentDescription = "Retry", tint = MaterialTheme.colorScheme.error)
        }
        state != null -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            val p = state.progress
            if (p == null) CircularWavyProgressIndicator(Modifier.size(36.dp))
            else CircularWavyProgressIndicator(progress = { p }, modifier = Modifier.size(36.dp))
        }
        else -> FilledTonalIconButton(onClick = onDownload) {
            Icon(Icons.Filled.Download, contentDescription = "Download")
        }
    }
}

@Composable
fun CcBadge(label: String = "CC", modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

fun fmtTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun fmtSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    bytes > 0 -> "${maxOf(1L, bytes / 1000)} KB"
    else -> "0 MB"
}

/**
 * Material 3 Expressive pull-to-refresh: the contained loading indicator, with a haptic tick when the
 * pull passes the trigger point and another when the refresh finishes.
 */
@Composable
fun ExpressivePullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberPullToRefreshState()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state) {
        var armed = false
        snapshotFlow { state.distanceFraction >= 1f }.collect { now ->
            if (now && !armed) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            armed = now
        }
    }
    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) {
        if (wasRefreshing && !refreshing) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        wasRefreshing = refreshing
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = state, isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        content = { content() },
    )
}


/** Small rounded label, e.g. a file size (Podium's download-size pill). */
@Composable
fun SizePill(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
}

/** Section title: accent colour, emphasized, with a double chevron (ported from Podium's Section). */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, badge: (@Composable () -> Unit)? = null) {
    Row(modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (badge != null) { badge(); Spacer(Modifier.width(8.dp)) }
        Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMediumEmphasized)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Rounded.DoubleArrow, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** Fills the left [state] fraction with the "left" content and the rest with the "right" one (Podium). */
@Composable
fun StateDisplayingComponent(state: Float, minimumState: Float = 0f, content: @Composable (left: Boolean) -> Unit) {
    val pill = CircleShape
    val shown = if (state == 0f || state.isNaN()) 0f else state.coerceAtLeast(minimumState)
    val leftHalf = GenericShape { size, _ -> addRect(Rect(0f, 0f, size.width * shown, size.height)) }
    val rightHalf = GenericShape { size, _ -> addRect(Rect(size.width * shown, 0f, size.width, size.height)) }
    Box(Modifier.clip(pill)) {
        Box(Modifier.clip(leftHalf)) { content(true) }
        Box(Modifier.clip(rightHalf)) { content(false) }
    }
}

/**
 * The split play button: the listened part is drawn in the accent colour, the rest in a quiet container.
 * Built from plain layers (no ToggleButton) so it doesn't depend on the experimental button API.
 */
@Composable
fun StateDisplayingToggleButton(
    state: Float,
    minimumState: Float = 0f,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.(contentColor: Color) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    StateDisplayingComponent(state, minimumState) { left ->
        val container = if (left) scheme.primary else if (checked) scheme.tertiaryContainer else scheme.secondaryContainer
        val color = if (left) scheme.onPrimary else if (checked) scheme.onTertiaryContainer else scheme.onSecondaryContainer
        Row(
            modifier.background(container).clickable { onCheckedChange(!checked) }
                .padding(horizontal = 20.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(color) }
    }
}


/** Material 3 Expressive style haptics: a crisp tick for presses, toggle ticks for play/pause. */
class Haptics(private val h: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    fun tap() = h.performHapticFeedback(HapticFeedbackType.ContextClick)
    fun toggle(on: Boolean) = h.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    fun tick() = h.performHapticFeedback(HapticFeedbackType.SegmentTick)
}

@Composable
fun rememberHaptics(): Haptics {
    val h = LocalHapticFeedback.current
    return remember(h) { Haptics(h) }
}
