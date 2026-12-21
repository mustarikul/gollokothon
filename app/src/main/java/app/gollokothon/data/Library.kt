package app.gollokothon.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * On-disk library: <externalFiles>/episodes/<videoId>/{meta.json, captions.json, audio.*}
 * meta.json is written last, so a half-finished download never shows up.
 */
class Library(ctx: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val root = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "episodes").also { it.mkdirs() }

    private val _episodes = MutableStateFlow(scan())
    val episodes: StateFlow<List<Episode>> = _episodes.asStateFlow()

    fun dir(id: String) = File(root, id)
    fun has(id: String) = File(dir(id), "meta.json").exists()
    fun audioFile(e: Episode) = File(dir(e.id), e.audio)

    fun cues(id: String): List<Cue> = runCatching {
        json.decodeFromString(ListSerializer(Cue.serializer()), File(dir(id), "captions.json").readText())
    }.getOrDefault(emptyList())

    fun save(e: Episode, cues: List<Cue>) {
        File(dir(e.id), "captions.json").writeText(json.encodeToString(ListSerializer(Cue.serializer()), cues))
        File(dir(e.id), "meta.json").writeText(json.encodeToString(Episode.serializer(), e))
        _episodes.value = scan()
    }

    fun delete(id: String) {
        dir(id).deleteRecursively()
        _episodes.value = scan()
    }

    private fun scan(): List<Episode> = (root.listFiles() ?: emptyArray())
        .mapNotNull { d ->
            runCatching { json.decodeFromString(Episode.serializer(), File(d, "meta.json").readText()) }.getOrNull()
        }
        .sortedByDescending { it.downloadedAt }
}
