@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import app.gollokothon.CrashLog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gollokothon.MainViewModel
import app.gollokothon.data.PlaylistStub

@Composable
fun AppRoot(vm: MainViewModel = viewModel(), openPlayerSignal: Int = 0) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openPlaylist by remember { mutableStateOf<PlaylistStub?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }

    val ui by vm.player.ui.collectAsStateWithLifecycle()
    val episodes by vm.library.collectAsStateWithLifecycle()
    val current = episodes.firstOrNull { it.id == ui.id }

    LaunchedEffect(openPlayerSignal) { if (openPlayerSignal > 0) showPlayer = true }

    val ctx = LocalContext.current
    var crash by remember { mutableStateOf(CrashLog.read(ctx)) }
    crash?.let { report ->
        AlertDialog(
            onDismissRequest = { CrashLog.clear(ctx); crash = null },
            title = { Text("The app crashed last time") },
            text = {
                Column {
                    Text("Tap Copy and send this to get it fixed.", style = MaterialTheme.typography.bodySmall)
                    Text(
                        report.take(1800),
                        fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp,
                        modifier = Modifier.padding(top = 8.dp).verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("crash", report))
                }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { CrashLog.clear(ctx); crash = null }) { Text("Dismiss") } },
        )
    }

    fun play(id: String) { vm.play(id); showPlayer = true }

    BackHandler(enabled = showPlayer) { showPlayer = false }
    BackHandler(enabled = !showPlayer && openPlaylist != null) { openPlaylist = null }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Column {
                    if (current != null) MiniPlayer(
                        title = current.title, thumb = vm.thumb(current), playing = ui.playing,
                        onToggle = vm.player::toggle, onOpen = { showPlayer = true },
                    )
                    NavigationBar {
                        NavigationBarItem(
                            selected = tab == 0, onClick = { tab = 0; openPlaylist = null },
                            icon = { Icon(Icons.Filled.Explore, null) }, label = { Text("Browse") },
                        )
                        NavigationBarItem(
                            selected = tab == 1, onClick = { tab = 1 },
                            icon = { Icon(Icons.Filled.VideoLibrary, null) }, label = { Text("Library") },
                        )
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(bottom = pad.calculateBottomPadding())) {
                when {
                    tab == 1 -> LibraryScreen(vm, ::play)
                    openPlaylist != null -> PlaylistScreen(vm, openPlaylist!!, { openPlaylist = null }, ::play)
                    else -> BrowseScreen(vm) { openPlaylist = it; vm.openPlaylist(it) }
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) { PlayerScreen(vm) { showPlayer = false } }
    }
}

@Composable
private fun MiniPlayer(title: String, thumb: Any?, playing: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(thumb, Modifier.size(44.dp), 10.dp)
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            IconButton(onClick = onToggle) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play")
            }
        }
    }
}
