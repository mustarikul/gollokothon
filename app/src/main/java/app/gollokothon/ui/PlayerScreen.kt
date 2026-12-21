@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

@Composable
fun PlayerScreen(vm: MainViewModel, onClose: () -> Unit) {
    val ui by vm.player.ui.collectAsStateWithLifecycle()
    val pos by vm.player.position.collectAsStateWithLifecycle()
    val cues by vm.cues.collectAsStateWithLifecycle()
    val episodes by vm.library.collectAsStateWithLifecycle()
    val ep = episodes.firstOrNull { it.id == ui.id }
    val bg = MaterialTheme.colorScheme.surface

    // Keep the screen awake while captions are scrolling by.
    val view = LocalView.current
    val keepOn = ui.playing && cues.isNotEmpty()
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    Surface(Modifier.fillMaxSize(), color = bg) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close player") }
                Thumb(ep?.let(vm::thumb), Modifier.size(48.dp), 12.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(ep?.title ?: "", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        ep?.channel ?: "", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                if (ep != null) {
                    val ctx = LocalContext.current
                    IconButton(onClick = {
                        // Open the same video in the official YouTube app at the current position.
                        vm.player.pause()
                        val uri = Uri.parse("https://www.youtube.com/watch?v=${ep.id}&t=${pos / 1000}s")
                        try {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: ActivityNotFoundException) {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in YouTube") }
                }
            }

            // Transcript (or artwork fallback)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (cues.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Thumb(ep?.let(vm::thumb), Modifier.fillMaxWidth().height(200.dp), 32.dp)
                        Text(
                            "No captions for this episode",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                } else {
                    Transcript(cues, pos, onSeek = vm.player::seekTo, modifier = Modifier.fillMaxSize())
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(48.dp)
                            .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f))))
                    )
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp)
                            .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg)))
                    )
                }
            }

            Controls(vm, ui.playing, ui.durationMs.takeIf { it > 0 } ?: ((ep?.durationSec ?: 0) * 1000), pos, ui.speed)
        }
    }
}

@Composable
private fun Controls(vm: MainViewModel, playing: Boolean, durationMs: Long, pos: Long, speed: Float) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val max = durationMs.coerceAtLeast(1).toFloat()

    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp)) {
        Slider(
            value = (if (dragging) dragValue else pos.toFloat()).coerceIn(0f, max),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { vm.player.seekTo(dragValue.toLong()); dragging = false },
            valueRange = 0f..max,
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = if (dragging) dragValue.toLong() else pos
            Text(fmtTime(shown), style = MaterialTheme.typography.labelMedium)
            Text("-" + fmtTime(durationMs - shown), style = MaterialTheme.typography.labelMedium)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = {
                val next = SPEEDS[(SPEEDS.indexOfFirst { it >= speed - 0.01f } + 1).mod(SPEEDS.size)]
                vm.player.setSpeed(next)
            }) { Text("${speed}x") }

            IconButton(onClick = { vm.player.skip(-10_000) }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.Replay10, "Back 10 seconds", Modifier.size(32.dp))
            }
            Box(
                Modifier.size(80.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { vm.player.toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (playing) "Pause" else "Play",
                    Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
            IconButton(onClick = { vm.player.skip(30_000) }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.Forward30, "Forward 30 seconds", Modifier.size(32.dp))
            }
            Box(Modifier.size(width = 64.dp, height = 1.dp)) // balances the speed button
        }
    }
}
