package app.gollokothon.data

import android.content.Context

/**
 * Captions generated offline (see tools/colab) and shipped inside the app as
 * assets/captions/<videoId>.bn.vtt. Used only when YouTube has no Bengali captions for a video.
 */
class BundledCaptions(private val ctx: Context) {
    private val suffix = ".bn.vtt"

    val ids: Set<String> by lazy {
        runCatching { ctx.assets.list("captions")?.filter { it.endsWith(suffix) }?.map { it.removeSuffix(suffix) }?.toSet() }
            .getOrNull() ?: emptySet()
    }

    fun has(id: String) = id in ids

    fun load(id: String): List<Cue>? = runCatching {
        ctx.assets.open("captions/$id$suffix").bufferedReader().use { Vtt.parse(it.readText()) }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    companion object {
        const val LANG = "bn (AI)"
        fun isAi(lang: String?) = lang?.contains("AI") == true
    }
}
