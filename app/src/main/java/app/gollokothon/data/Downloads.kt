package app.gollokothon.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import kotlin.math.abs

private const val ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip"
private const val VR_UA = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
private const val IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

/** Downloads audio + Bengali captions + thumbnail. Two at a time, the rest queue. */
class Downloads(
    private val lib: Library,
    private val http: OkHttpClient,
    private val cc: CaptionIndex,
    private val bundled: BundledCaptions,
    private val compact: () -> Boolean,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    private val _state = MutableStateFlow<Map<String, DlState>>(emptyMap())
    val state: StateFlow<Map<String, DlState>> = _state.asStateFlow()

    private fun set(id: String, s: DlState?) = _state.update { if (s == null) it - id else it + (id to s) }

    /** True while any download is queued or running. */
    fun busy() = _state.value.values.any { it.error == null }

    fun start(v: VideoStub, playlist: PlaylistStub?) {
        val cur = _state.value[v.id]
        if ((cur != null && cur.error == null) || lib.has(v.id)) return
        set(v.id, DlState(null, "Queued"))
        scope.launch {
            gate.withPermit {
                try {
                    run(v, playlist)
                    set(v.id, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lib.dir(v.id).deleteRecursively()
                    set(v.id, DlState(null, "Failed", friendlyError(e)))
                }
            }
        }
    }

    /** Episodes downloaded without captions get the bundled ones as soon as the app ships them. */
    fun applyBundled() {
        scope.launch {
            lib.episodes.value.filter { !it.hasCaptions && bundled.has(it.id) }.forEach { e ->
                val cues = bundled.load(e.id) ?: return@forEach
                runCatching { lib.setCaptions(e, cues, BundledCaptions.LANG) }
            }
        }
    }

    /** Older downloads may have no saved thumbnail; fetch one so the library never shows blanks. */
    fun repairThumbs() {
        scope.launch {
            lib.episodes.value.filter { it.localThumb == null }.forEach { e ->
                if (saveThumb(e.id, lib.thumbFile(e.id), emptyList())) lib.updateMeta(e.copy(localThumb = "thumb.jpg"))
            }
        }
    }

    private fun run(v: VideoStub, playlist: PlaylistStub?) {
        set(v.id, DlState(null, "Fetching info"))
        val info = StreamInfo.getInfo(ServiceList.YouTube, v.url)

        val candidates = pickCandidates(info)
        if (candidates.isEmpty()) error("No downloadable audio stream found")

        set(v.id, DlState(null, "Captions"))
        var (cues, lang) = runCatching { fetchCues(info) }.getOrDefault(emptyList<Cue>() to null)
        cc.set(v.id, cues.isNotEmpty())
        if (cues.isEmpty()) {
            // YouTube has no Bengali captions (often it guessed Hindi): use the ones shipped with the app.
            bundled.load(v.id)?.let { cues = it; lang = BundledCaptions.LANG }
        }

        val dir = lib.dir(v.id).apply { mkdirs() }
        val gotThumb = saveThumb(v.id, lib.thumbFile(v.id), info.thumbnails.sortedByDescending { it.height }.map { it.url })

        val part = File(dir, "audio.part")
        var chosen: AudioStream? = null
        var lastError: Throwable? = null
        var attempt = 0
        search@ for (round in 0..1) {
            // Round 2 asks YouTube for fresh stream links: the first set may have come from a client
            // that is currently being refused.
            val streams = if (round == 0) candidates else
                runCatching { pickCandidates(StreamInfo.getInfo(ServiceList.YouTube, v.url)) }.getOrDefault(emptyList())
            for (a in streams) for (viaHeader in listOf(false, true)) {
                attempt++
                try {
                    fetchAudio(a, part, viaHeader) {
                        set(v.id, DlState(it, if (attempt == 1) "Downloading audio" else "Downloading audio (try $attempt)"))
                    }
                    chosen = a
                    break@search
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lastError = e
                    part.delete()
                }
            }
        }
        val audio = chosen ?: throw (lastError ?: IllegalStateException("Audio download failed"))

        val audioName = "audio.${audio.format?.suffix ?: "m4a"}"
        part.renameTo(File(dir, audioName))

        lib.save(
            Episode(
                id = v.id,
                title = info.name.ifBlank { v.title },
                channel = info.uploaderName ?: v.uploader,
                durationSec = if (info.duration > 0) info.duration else v.durationSec,
                thumb = YouTubeRepo.thumbUrl(v.id),
                audio = audioName,
                hasCaptions = cues.isNotEmpty(),
                captionLang = lang,
                downloadedAt = System.currentTimeMillis(),
                playlist = playlist?.name,
                playlistUrl = playlist?.url,
                localThumb = if (gotThumb) "thumb.jpg" else null,
            ),
            cues,
        )
    }

    private fun clientOf(url: String) = Regex("[?&]c=([A-Z0-9_]+)").find(url)?.groupValues?.get(1) ?: "?"

    /** Clients that currently get through most reliably first; WEB-style links often need a PO token. */
    private fun clientRank(url: String) = when (clientOf(url)) {
        "ANDROID_VR" -> 0
        "ANDROID" -> 1
        "IOS" -> 2
        else -> 3
    }

    private fun pickCandidates(info: StreamInfo): List<AudioStream> {
        val usable = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val best = usable.sortedWith(
            compareBy<AudioStream> { clientRank(it.content) }
                .thenByDescending { it.format == MediaFormat.M4A }
                .thenByDescending { it.averageBitrate }
        )
        val ordered = if (compact()) {
            // Compact: Opus stream closest to ~70 kbps (still clear for speech), best as fallback.
            val opus = usable.filter { it.format == MediaFormat.WEBMA_OPUS && it.averageBitrate > 0 }
                .sortedWith(compareBy<AudioStream> { abs(it.averageBitrate - 70) }.thenBy { clientRank(it.content) })
            opus + best.filter { it !in opus }
        } else best
        return ordered.take(6)
    }

    private fun get(url: String, ua: String = USER_AGENT): ByteArray =
        http.newCall(Request.Builder().url(url).header("User-Agent", ua).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body.bytes()
        }

    private fun saveThumb(id: String, out: File, extra: List<String>): Boolean {
        out.parentFile?.mkdirs()
        val urls = listOf("https://i.ytimg.com/vi/$id/hq720.jpg") + extra + YouTubeRepo.thumbUrl(id)
        for (u in urls) {
            val bytes = runCatching { get(u) }.getOrNull() ?: continue
            if (bytes.size > 2000) { out.writeBytes(bytes); return true }
        }
        return false
    }

    private fun fetchCues(info: StreamInfo): Pair<List<Cue>, String?> {
        val pick = pickBengali(info.subtitles) ?: return emptyList<Cue>() to null
        if (!pick.isUrl) return emptyList<Cue>() to null
        val url = pick.content.let {
            if (Regex("fmt=[^&]*").containsMatchIn(it)) it.replace(Regex("fmt=[^&]*"), "fmt=vtt") else "$it&fmt=vtt"
        }
        val text = String(get(url), Charsets.UTF_8)
        val tag = pick.languageTag + if (pick.isAutoGenerated) " (auto)" else ""
        return Vtt.parse(text) to tag
    }

    private fun userAgentFor(url: String): String =
        when (Regex("[?&]c=([A-Z0-9_]+)").find(url)?.groupValues?.get(1)) {
            "ANDROID_VR" -> VR_UA
            "ANDROID" -> ANDROID_UA
            "IOS" -> IOS_UA
            else -> USER_AGENT
        }

    /**
     * googlevideo throttles long single requests and 403s requests whose User-Agent doesn't match the
     * client that minted the URL. So: ~9.5 MB chunks via the `range` URL parameter (what NewPipe does),
     * with the matching client User-Agent.
     */
    private fun fetchAudio(stream: AudioStream, out: File, viaHeader: Boolean, onProgress: (Float) -> Unit) {
        val base = stream.content
        val ua = userAgentFor(base)
        val total = stream.itagItem?.contentLength?.takeIf { it > 0 } ?: -1L
        val chunk = 9_500_000L
        var pos = 0L
        var n = 0
        out.outputStream().buffered().use { os ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val end = if (total > 0) minOf(pos + chunk - 1, total - 1) else pos + chunk - 1
                val wanted = end - pos + 1
                val sep = if (base.contains('?')) "&" else "?"
                // Two ways to ask for a byte range; some links only accept one of them.
                val req = Request.Builder()
                    .url(if (viaHeader) base else "$base${sep}range=$pos-$end&rn=${++n}")
                    .header("User-Agent", ua)
                    .apply { if (viaHeader) header("Range", "bytes=$pos-$end") }
                    .build()
                var read = 0L
                var finished = false
                http.newCall(req).execute().use { r ->
                    if (r.code == 416 && pos > 0) { finished = true; return@use }
                    if (!r.isSuccessful) error("Audio HTTP ${r.code} (${clientOf(base)})")
                    r.body.byteStream().use { ins ->
                        while (true) {
                            val k = ins.read(buf)
                            if (k < 0) break
                            os.write(buf, 0, k)
                            read += k
                            if (total > 0) onProgress(((pos + read).toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                pos += read
                if (finished || read == 0L || read < wanted || (total > 0 && pos >= total)) break
            }
        }
        if (pos == 0L) error("Empty audio response")
        if (total > 0 && pos < total) error("Incomplete download ($pos of $total bytes)")
    }
}
