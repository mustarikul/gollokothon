package app.gollokothon.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * On-disk library: <externalFiles>/episodes/<videoId>/{meta.json, captions.json, thumb.jpg, audio.*}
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
    fun audioSize(e: Episode): Long = audioFile(e).length()
    fun totalBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    fun thumbFile(id: String) = File(dir(id), "thumb.jpg")

    /** Local copy if we have one (works offline, never fails), else the remote URL. */
    fun thumbModel(e: Episode): Any? = e.localThumb?.let { File(dir(e.id), it) }?.takeIf { it.exists() } ?: e.thumb

    fun cues(id: String): List<Cue> = runCatching {
        json.decodeFromString(ListSerializer(Cue.serializer()), File(dir(id), "captions.json").readText())
    }.getOrDefault(emptyList())

    private fun writeMeta(e: Episode) =
        File(dir(e.id), "meta.json").writeText(json.encodeToString(Episode.serializer(), e))

    fun save(e: Episode, cues: List<Cue>) {
        File(dir(e.id), "captions.json").writeText(json.encodeToString(ListSerializer(Cue.serializer()), cues))
        writeMeta(e)
        _episodes.value = scan()
    }

    fun updateMeta(e: Episode) {
        if (!has(e.id)) return
        writeMeta(e)
        _episodes.value = scan()
    }

    /** Tag episodes that don't belong to a playlist yet. */
    fun assignPlaylist(ids: Set<String>, name: String, url: String) {
        val todo = _episodes.value.filter { it.playlist == null && it.id in ids }
        if (todo.isEmpty()) return
        todo.forEach { writeMeta(it.copy(playlist = name, playlistUrl = url)) }
        _episodes.value = scan()
    }

    /** Attach (or replace) captions on an episode that's already downloaded. */
    fun setCaptions(e: Episode, cues: List<Cue>, lang: String) {
        if (!has(e.id)) return
        File(dir(e.id), "captions.json").writeText(json.encodeToString(ListSerializer(Cue.serializer()), cues))
        writeMeta(e.copy(hasCaptions = true, captionLang = lang))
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
