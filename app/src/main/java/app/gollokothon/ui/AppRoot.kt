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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateMapOf
import app.gollokothon.data.Channel
import app.gollokothon.data.PlaylistStub

/** Where the user is inside one channel tab: home → playlist → story. Kept per tab. */
private data class Nav(val playlist: PlaylistStub? = null, val story: String? = null)

@Composable
fun AppRoot(vm: MainViewModel = viewModel(), openPlayerSignal: Int = 0) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val navs = remember { mutableStateMapOf<Channel, Nav>() }
    val channel = Channel.entries[tab]
    val nav = navs[channel] ?: Nav()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }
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
    BackHandler(enabled = !showPlayer && nav.story != null) { navs[channel] = nav.copy(story = null) }
    BackHandler(enabled = !showPlayer && nav.story == null && nav.playlist != null) { navs[channel] = Nav() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    if (current != null) MiniPlayer(
                        title = current.title, thumb = vm.thumb(current), playing = ui.playing,
                        onToggle = vm.player::toggle, onOpen = { showPlayer = true },
                    )
                    NavigationBar {
                        Channel.entries.forEachIndexed { i, ch ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { if (tab == i) navs[ch] = Nav() else tab = i },
                                icon = {
                                    Icon(if (ch == Channel.SHORT) Icons.Filled.Bolt else Icons.AutoMirrored.Filled.MenuBook, null)
                                },
                                label = { Text(ch.tabLabel) },
                            )
                        }
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(bottom = pad.calculateBottomPadding())) {
                val pl = nav.playlist
                when {
                    pl == null -> HomeScreen(vm, channel) { navs[channel] = Nav(playlist = it) }
                    nav.story == null -> PlaylistScreen(
                        vm, pl, onBack = { navs[channel] = Nav() },
                        onOpenStory = { navs[channel] = nav.copy(story = it) }, onPlay = ::play,
                    )
                    else -> StoryScreen(
                        vm, pl, nav.story, onBack = { navs[channel] = nav.copy(story = null) }, onPlay = ::play,
                    )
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
