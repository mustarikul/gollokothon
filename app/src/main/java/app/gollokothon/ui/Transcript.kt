package app.gollokothon.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gollokothon.data.Cue

/** Index of the last cue that has started, or -1. */
fun activeIndex(cues: List<Cue>, posMs: Long): Int {
    var lo = 0; var hi = cues.lastIndex; var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (cues[mid].s <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

/** Apple Podcasts-style synced transcript: current line bright, others dim, tap a line to seek. */
@Composable
fun Transcript(cues: List<Cue>, positionMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val active = activeIndex(cues, positionMs)
    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }

    // Dim lines are an OPAQUE blend of text over background, not a translucent text colour.
    // Translucent colour makes overlapping Bengali glyph parts (conjuncts, matras) draw twice and
    // look brighter where they overlap; a solid colour renders every glyph evenly.
    val on = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val dim = remember(on, surface) { lerp(surface, on, 0.42f) }

    // Dragging the list by hand pauses auto-follow.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false }
    }
    LaunchedEffect(active, follow) {
        if (follow && active >= 0) {
            val offset = -(listState.layoutInfo.viewportSize.height / 3)
            listState.animateScrollToItem(active, offset)
        }
    }

    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 120.dp),
        ) {
            itemsIndexed(cues, key = { i, c -> "$i-${c.s}" }) { i, cue ->
                val color by animateColorAsState(
                    if (i == active) on else dim,
                    label = "cue",
                )
                Text(
                    cue.t,
                    color = color,
                    fontSize = 26.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { follow = true; onSeek(cue.s) }
                        .padding(vertical = 10.dp),
                )
            }
        }
        AnimatedVisibility(
            visible = !follow,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = { follow = true },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(Icons.Filled.MyLocation, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Jump to current line", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
