@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gollokothon.MainViewModel
import app.gollokothon.data.UpdateState
import coil3.SingletonImageLoader

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)

@Composable
private fun Heading(text: String) = Text(
    text, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
)

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
)

/** Settings: appearance, colours, audio quality and storage (including "delete all downloads"). */
@Composable
fun SettingsDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val episodeCount = vm.library.collectAsStateWithLifecycle().value.size
    val ctx = LocalContext.current
    val loader = remember { SingletonImageLoader.get(ctx) }
    val haptics = rememberHaptics()
    val compact by vm.compact.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val artwork by vm.artworkColors.collectAsStateWithLifecycle()
    var downloads by remember { mutableLongStateOf(vm.downloadsBytes()) }
    var cache by remember { mutableLongStateOf(loader.diskCache?.size ?: 0L) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The update card lives in the main window, so close this dialog when it opens.
    val updateShown by vm.showUpdate.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(updateShown) { if (updateShown) onDismiss() }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete all downloads?") },
        text = { Text("This removes all $episodeCount downloaded episodes (audio and captions) from this phone. You can download them again later.") },
        confirmButton = {
            TextButton(onClick = {
                haptics.tap(); vm.deleteAllDownloads(); downloads = vm.downloadsBytes(); confirmDelete = false
            }) { Text("Delete all") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Heading("Theme")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                        FilterChip(selected = theme == i, onClick = { haptics.tick(); vm.setTheme(i) }, label = { Text(label) })
                    }
                }

                Heading("Colours")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !artwork, onClick = { haptics.tick(); vm.setArtworkColors(false) }, label = { Text("System") })
                    FilterChip(selected = artwork, onClick = { haptics.tick(); vm.setArtworkColors(true) }, label = { Text("Dynamic") })
                }
                Hint(
                    if (artwork) "Colours follow the artwork of what's playing, and of the playlist you're browsing."
                    else "Colours follow your phone's Material You wallpaper colours everywhere."
                )

                Heading("Audio quality for new downloads")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !compact, onClick = { haptics.tick(); vm.setCompact(false) }, label = { Text("Best") })
                    FilterChip(selected = compact, onClick = { haptics.tick(); vm.setCompact(true) }, label = { Text("Compact") })
                }
                Hint(
                    if (compact) "Opus around 70 kbps: roughly half the size, still clear for speech."
                    else "YouTube's highest audio quality, about 128 kbps AAC (roughly 1 MB per minute)."
                )

                Heading("App updates")
                val update by vm.update.collectAsStateWithLifecycle()
                Text("Installed version: ${vm.currentVersion}", style = MaterialTheme.typography.bodyLarge)
                Hint(
                    when (val u = update) {
                        is UpdateState.Checking -> "Checking GitHub…"
                        is UpdateState.UpToDate -> "You're on the latest version."
                        is UpdateState.Available -> "Version ${u.info.version} is available."
                        is UpdateState.Failed -> u.message
                        else -> "Updates come from this app's GitHub releases."
                    }
                )
                val available = update is UpdateState.Available || update is UpdateState.NeedsPermission ||
                    update is UpdateState.Failed && (update as UpdateState.Failed).info != null
                FilledTonalButton(
                    onClick = { haptics.tap(); if (available) vm.openUpdate() else vm.checkForUpdate(auto = false) },
                    enabled = update !is UpdateState.Checking,
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(if (available) "View update" else "Check for updates") }

                Heading("Storage")
                Text("Downloaded episodes: ${mb(downloads)}", style = MaterialTheme.typography.bodyLarge)
                Hint("$episodeCount episodes. Audio only (plus captions and one small thumbnail each); no video is ever downloaded.")
                FilledTonalButton(
                    onClick = { haptics.tap(); confirmDelete = true },
                    enabled = episodeCount > 0,
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Delete all downloads") }

                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Image cache: ${mb(cache)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        loader.diskCache?.clear(); loader.memoryCache?.clear()
                        cache = loader.diskCache?.size ?: 0L
                    }) { Text("Clear") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
