package app.gollokothon.data

import kotlinx.serialization.Serializable

/** One timed caption line. s/e are start/end in milliseconds. */
@Serializable
data class Cue(val s: Long, val e: Long, val t: String)

/** A downloaded episode, persisted as meta.json next to its audio and captions. */
@Serializable
data class Episode(
    val id: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val thumb: String?,
    val audio: String,
    val hasCaptions: Boolean,
    val captionLang: String?,
    val downloadedAt: Long,
    val playlist: String? = null,
    val playlistUrl: String? = null,
    val localThumb: String? = null,
)

@Serializable
data class PlaylistStub(val url: String, val name: String, val count: Long, val thumb: String?)

@Serializable
data class VideoStub(
    val id: String,
    val url: String,
    val title: String,
    val durationSec: Long,
    val thumb: String?,
    val uploader: String,
)

data class DlState(val progress: Float?, val stage: String, val error: String? = null)

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val message: String) : Load<Nothing>
}
