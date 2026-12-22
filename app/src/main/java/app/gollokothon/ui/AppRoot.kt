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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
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
                    if (current != null) ArtworkTheme(rememberSeed(vm, current.id, vm.thumb(current))) { MiniPlayer(
                        vm = vm, title = current.title, subtitle = current.playlist ?: current.channel, thumb = vm.thumb(current), playing = ui.playing,
                        onToggle = vm.player::toggle, onOpen = { showPlayer = true },
                    ) }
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
                val plSeed = rememberSeed(vm, pl?.url, pl?.thumb)
                ArtworkTheme(if (pl != null) plSeed else null) {
                when {
                    pl == null -> HomeScreen(vm, channel, onPlay = ::play) { navs[channel] = Nav(playlist = it) }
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
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            ArtworkTheme(rememberSeed(vm, current?.id, current?.let(vm::thumb))) { PlayerScreen(vm) { showPlayer = false } }
        }
    }
}

/** Floating pill player, as in Podium: round artwork, title, wavy progress and a tonal play/pause toggle. */
@Composable
private fun MiniPlayer(vm: MainViewModel, title: String, subtitle: String, thumb: Any?, playing: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val pos by vm.player.position.collectAsStateWithLifecycle()
    val ui by vm.player.ui.collectAsStateWithLifecycle()
    val frac = if (ui.durationMs > 0) (pos.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(70.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape),
        shape = CircleShape,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ),
        onClick = onOpen,
    ) {
        Row(Modifier.padding(8.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(ui.buffering, label = "art") { loading ->
                if (loading) ContainedLoadingIndicator(Modifier.size(54.dp))
                else Thumb(thumb, Modifier.size(54.dp).clip(CircleShape), 27.dp)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
                Text(
                    subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.height(4.dp))
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.secondary,
                    progress = { frac },
                    amplitude = { if (playing) 1f else 0f },
                )
            }
            Spacer(Modifier.width(16.dp))
            FilledTonalIconToggleButton(checked = playing, onCheckedChange = { onToggle() }) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
            }
        }
    }
}
