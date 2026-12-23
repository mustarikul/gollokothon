@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel
import app.gollokothon.R
import app.gollokothon.data.ReleaseInfo
import app.gollokothon.data.UpdateState

/**
 * Full-screen update card: the app logo in the middle with a wavy progress ring around it that fills
 * while the APK downloads and spins while it installs. Shown when a newer GitHub release exists.
 */
@Composable
fun UpdateOverlay(vm: MainViewModel) {
    val show by vm.showUpdate.collectAsStateWithLifecycle()
    val state by vm.update.collectAsStateWithLifecycle()
    val info: ReleaseInfo? = when (val s = state) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Installing -> s.info
        is UpdateState.NeedsPermission -> s.info
        is UpdateState.Failed -> s.info
        else -> null
    }
    val busy = state is UpdateState.Downloading || state is UpdateState.Installing
    val visible = show && info != null
    BackHandler(enabled = visible && !busy) { vm.dismissUpdate() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.96f),
    ) {
        if (info != null) UpdateCard(vm, info, state, busy)
    }
}

@Composable
private fun UpdateCard(vm: MainViewModel, info: ReleaseInfo, state: UpdateState, busy: Boolean) {
    val ctx = LocalContext.current
    val haptics = rememberHaptics()
    val progress = (state as? UpdateState.Downloading)?.progress
    val animated by animateFloatAsState(progress ?: 0f, label = "dl")

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))

            Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                when (state) {
                    is UpdateState.Downloading ->
                        if (progress == null) CircularWavyProgressIndicator(Modifier.size(240.dp))
                        else CircularWavyProgressIndicator(progress = { animated }, modifier = Modifier.size(240.dp))
                    is UpdateState.Installing -> CircularWavyProgressIndicator(Modifier.size(240.dp))
                    else -> CircularWavyProgressIndicator(progress = { 1f }, modifier = Modifier.size(240.dp), amplitude = { 0f })
                }
                Box(
                    Modifier.size(168.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painterResource(R.drawable.ic_fg), null,
                        Modifier.size(168.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                when (state) {
                    is UpdateState.Downloading -> "Downloading update"
                    is UpdateState.Installing -> "Installing"
                    is UpdateState.Failed -> "Update didn't finish"
                    is UpdateState.NeedsPermission -> "One quick permission"
                    else -> "Update available"
                },
                style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when (state) {
                    is UpdateState.Downloading ->
                        if (progress != null) "${(animated * 100).toInt()}%  of ${mbText(info.sizeBytes)}" else "Starting…"
                    is UpdateState.Installing -> "Almost done. The app will restart by itself."
                    is UpdateState.Failed -> state.message
                    is UpdateState.NeedsPermission -> "Allow Golpokothon to install apps so it can update itself, then come back and tap Update."
                    else -> "Version ${vm.currentVersion}  →  ${info.version}  ·  ${mbText(info.sizeBytes)}"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (!busy) {
                Spacer(Modifier.height(20.dp))
                Column(
                    Modifier
                        .weight(2f, fill = false)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(20.dp),
                ) {
                    Text("What's new", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        val lines = remember(info.notes) { notesToLines(info.notes) }
                        if (lines.isEmpty()) Text("Improvements and fixes.", style = MaterialTheme.typography.bodyMedium)
                        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp)) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))

            AnimatedContent(busy, label = "buttons", modifier = Modifier.animateContentSize()) { working ->
                if (working) Spacer(Modifier.height(56.dp)) else Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { haptics.tap(); vm.dismissUpdate(); vm.resetUpdate() },
                        modifier = Modifier.height(56.dp),
                    ) { Text("Later") }
                    Button(
                        onClick = {
                            haptics.tap()
                            if (state is UpdateState.NeedsPermission || !vm.canInstallUpdates()) {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } else vm.installUpdate(info)
                        },
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(
                            when (state) {
                                is UpdateState.NeedsPermission -> "Open settings"
                                is UpdateState.Failed -> "Try again"
                                else -> "Update now"
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun mbText(bytes: Long) = if (bytes > 0) "%.0f MB".format(bytes / 1_000_000.0) else "—"

/** GitHub release notes are Markdown; show them as plain readable lines. */
private fun notesToLines(md: String): List<String> =
    md.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("**Full Changelog**", ignoreCase = true) }
        .map { line ->
            line.trimStart('#', ' ')
                .replace(Regex("^[-*]\\s+"), "•  ")
                .replace("**", "").replace("`", "")
                .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        }
        .filter { it.isNotBlank() }
