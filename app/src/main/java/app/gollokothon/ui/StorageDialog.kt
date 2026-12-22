@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import coil3.SingletonImageLoader

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)

@Composable
fun StorageDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val episodeCount = vm.library.collectAsStateWithLifecycle().value.size
    val ctx = LocalContext.current
    val loader = remember { SingletonImageLoader.get(ctx) }
    val compact by vm.compact.collectAsStateWithLifecycle()
    var downloads by remember { mutableLongStateOf(vm.downloadsBytes()) }
    var cache by remember { mutableLongStateOf(loader.diskCache?.size ?: 0L) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text("Downloaded episodes: ${mb(downloads)}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "$episodeCount episodes. This is audio only (plus captions and one small thumbnail each). " +
                        "No video is ever downloaded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Image cache: ${mb(cache)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = {
                        loader.diskCache?.clear(); loader.memoryCache?.clear()
                        cache = loader.diskCache?.size ?: 0L
                    }) { Text("Clear") }
                }
                Text(
                    "Audio quality for new downloads",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
                Row {
                    FilterChip(selected = !compact, onClick = { vm.setCompact(false) }, label = { Text("Best") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = compact, onClick = { vm.setCompact(true) }, label = { Text("Compact") })
                }
                Text(
                    if (compact) "Opus around 70 kbps: roughly half the size, still clear for speech."
                    else "YouTube's highest audio quality, about 128 kbps AAC (roughly 1 MB per minute).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
