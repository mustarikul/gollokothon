@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.gollokothon.data.Stories
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateMapOf
import app.gollokothon.data.Channel
import app.gollokothon.data.PlaylistStub

/** Position spring for page changes: critically damped, so screens glide in without overshooting the edge. */
internal val NavSpring = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(
    dampingRatio = 1f, stiffness = 380f, visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold,
)

/** Where the user is inside one channel tab: home → playlist → story. Kept per tab. */
private data class Nav(val playlist: PlaylistStub? = null, val story: String? = null)

@Composable
fun AppRoot(vm: MainViewModel = viewModel(), openPlayerSignal: Int = 0) {
    val pagerState = rememberPagerState { Channel.entries.size }
    val scope = rememberCoroutineScope()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val haptics = rememberHaptics()
    val tab = pagerState.currentPage
    val navs = remember { mutableStateMapOf<Channel, Nav>() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }
    var showPlayer by rememberSaveable { mutableStateOf(false) }

    val ui by vm.player.ui.collectAsStateWithLifecycle()
    val episodes by vm.library.collectAsStateWithLifecycle()
    val current = episodes.firstOrNull { it.id == ui.id }
    // The whole app follows the artwork colours of whatever is playing.
    val curSeed = rememberSeed(vm, current?.id, current?.let(vm::thumb))

    // Scroll positions live here so they survive leaving and re-entering a screen.
    val gridStates = Channel.entries.associateWith { rememberLazyGridState() }
    val listStates = remember { mutableMapOf<String, LazyListState>() }

    LaunchedEffect(Unit) { vm.checkForUpdate(auto = true) }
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

    ArtworkTheme(curSeed) {
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    if (current != null) MiniPlayer(
                        vm = vm,
                        title = Stories.displayTitle(current.title),
                        subtitle = Stories.byline(current.title, current.playlist, current.channel),
                        thumb = vm.thumb(current), playing = ui.playing,
                        onToggle = { haptics.toggle(!ui.playing); vm.player.toggle() },
                        onOpen = { haptics.tap(); showPlayer = true },
                    )
                    NavigationBar {
                        Channel.entries.forEachIndexed { i, ch ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = {
                                    haptics.tick()
                                    if (tab == i) navs[ch] = Nav()
                                    else scope.launch { pagerState.animateScrollToPage(i, animationSpec = spatial) }
                                },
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
            // Short and Long are pages of a pager: swipe between them or tap the bar (expressive spring).
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.padding(bottom = pad.calculateBottomPadding()),
            ) { page ->
                val ch = Channel.entries[page]
                val n = navs[ch] ?: Nav()
                val d = if (n.playlist == null) 0 else if (n.story == null) 1 else 2
                PredictiveBackLayers(
                    depth = d,
                    enabled = !showPlayer && pagerState.currentPage == page,
                    onPop = { navs[ch] = if (d == 2) n.copy(story = null) else Nav() },
                ) { level ->
                    BrowseLevel(
                        vm, ch, n, level, gridStates.getValue(ch),
                        listState = { listStates.getOrPut(it) { LazyListState() } },
                        onPlay = ::play, onNav = { navs[ch] = it },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically(NavSpring) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(NavSpring) { it } + fadeOut(tween(160)),
        ) {
            PlayerScreen(
                vm,
                onClose = { haptics.tap(); showPlayer = false },
                onOpenLocation = {
                    current?.let { e ->
                        vm.locate(e)?.let { (ch, p, story) ->
                            navs[ch] = Nav(p, story)
                            scope.launch { pagerState.scrollToPage(ch.ordinal) }
                            showPlayer = false
                        }
                    }
                },
            )
        }
        UpdateOverlay(vm)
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

@Composable
private fun BrowseLevel(
    vm: MainViewModel, channel: Channel, nav: Nav, level: Int, gridState: LazyGridState,
    listState: (String) -> LazyListState, onPlay: (String) -> Unit, onNav: (Nav) -> Unit,
) {
    val pl = nav.playlist
    if (level == 0 || pl == null) {
        HomeScreen(
            vm, channel, gridState, onPlay,
            onOpen = { onNav(Nav(playlist = it)) },
            onOpenEpisode = { p, story -> onNav(Nav(p, story)) },
        )
        return
    }
    ArtworkTheme(rememberSeed(vm, pl.url, pl.thumb)) {
        val story = nav.story
        if (level == 1 || story == null) PlaylistScreen(
            vm, pl, listState(pl.url),
            onBack = { onNav(Nav()) },
            onOpenStory = { onNav(Nav(pl, it)) },
            onPlay = onPlay,
        ) else StoryScreen(
            vm, pl, story, listState(pl.url + "#" + story),
            onBack = { onNav(Nav(pl)) },
            onPlay = onPlay,
        )
    }
}

/**
 * Browse levels (home → playlist → story) with the Material 3 predictive back animation: while the
 * gesture is in progress the current screen shrinks, rounds its corners and slides toward the swiped
 * edge, revealing the previous screen underneath. Releasing commits; cancelling springs back.
 */
@Composable
private fun PredictiveBackLayers(
    depth: Int,
    enabled: Boolean,
    onPop: () -> Unit,
    content: @Composable (level: Int) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val dragging by remember { derivedStateOf { progress.value > 0f } }
    var committedByGesture by remember { mutableStateOf(false) }
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    PredictiveBackHandler(enabled = enabled && depth > 0) { events ->
        try {
            events.collect { e -> edge = e.swipeEdge; progress.snapTo(e.progress) }
            progress.animateTo(1f, tween(160))
            committedByGesture = true   // the gesture already played the exit; skip the slide
            onPop()
            progress.snapTo(0f)
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            committedByGesture = false
        } catch (c: CancellationException) {
            withContext(NonCancellable) { progress.animateTo(0f, tween(220)) }
            throw c
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (dragging && depth > 0) Box(
            Modifier.fillMaxSize().graphicsLayer {
                val s = 0.94f + 0.06f * progress.value
                scaleX = s; scaleY = s
            }
        ) { content(depth - 1) }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = progress.value
                val s = 1f - 0.1f * p
                scaleX = s; scaleY = s
                translationX = (if (edge == BackEventCompat.EDGE_LEFT) 1f else -1f) * size.width * 0.05f * p
                if (p > 0f) { clip = true; shape = RoundedCornerShape((28 * p).dp) }
            }
        ) {
            // Shared-axis style slide + fade with an expressive spring. Forward: the new screen comes in
            // on top; back: the screen you leave stays on top and slides away, revealing the one below.
            AnimatedContent(
                targetState = depth,
                transitionSpec = {
                    val forward = targetState > initialState
                    when {
                        committedByGesture -> EnterTransition.None togetherWith ExitTransition.None
                        forward -> (slideInHorizontally(NavSpring) { it / 3 } + fadeIn(fade)) togetherWith
                            (slideOutHorizontally(NavSpring) { -it / 6 } + fadeOut(fade))
                        else -> (slideInHorizontally(NavSpring) { -it / 6 } + fadeIn(fade)) togetherWith
                            (slideOutHorizontally(NavSpring) { it / 3 } + fadeOut(fade))
                    }.apply { targetContentZIndex = if (forward) 1f else -1f }
                },
                label = "browse",
            ) { level -> content(level) }
        }
    }
}
