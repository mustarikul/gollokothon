package app.gollokothon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.File

object YouTubeRepo {
    const val CHANNEL_URL = "https://www.youtube.com/@kollol2.0"
    private const val MAX_PAGES = 15
    private val service get() = ServiceList.YouTube
    private val json = Json { ignoreUnknownKeys = true }
    private var cacheDir: File? = null

    /** Browse results are cached as JSON so playlists open instantly and work offline. */
    fun init(dir: File) { cacheDir = File(dir, "browse-cache").also { it.mkdirs() } }

    private fun <T> read(name: String, s: KSerializer<T>): T? {
        val d = cacheDir ?: return null
        return runCatching { json.decodeFromString(s, File(d, name).readText()) }.getOrNull()
    }

    private fun <T> write(name: String, s: KSerializer<T>, v: T) {
        val d = cacheDir ?: return
        runCatching { File(d, name).writeText(json.encodeToString(s, v)) }
    }

    private fun listKey(url: String) =
        Regex("list=([\\w-]+)").find(url)?.groupValues?.get(1) ?: Integer.toHexString(url.hashCode())

    fun cachedPlaylists(): List<PlaylistStub>? =
        read("playlists.json", ListSerializer(PlaylistStub.serializer()))?.distinctBy { it.url }

    fun cachedVideos(playlistUrl: String): List<VideoStub>? =
        read("videos_${listKey(playlistUrl)}.json", ListSerializer(VideoStub.serializer()))?.distinctBy { it.id }

    private fun InfoItem.bestThumb() = thumbnails.maxByOrNull { it.height }?.url

    private fun videoId(url: String): String =
        Regex("[?&]v=([\\w-]{6,})").find(url)?.groupValues?.get(1) ?: url.substringAfterLast('/')

    /** Small, always-16:9, always-present YouTube thumbnail. */
    fun thumbUrl(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"

    suspend fun playlists(): List<PlaylistStub> = withContext(Dispatchers.IO) {
        val channel = ChannelInfo.getInfo(service, CHANNEL_URL)
        val tab = channel.tabs.firstOrNull { ChannelTabs.PLAYLISTS in it.contentFilters }
            ?: error("Channel has no Playlists tab")
        val first = ChannelTabInfo.getInfo(service, tab)
        val items = first.relatedItems.toMutableList()
        var next = first.nextPage
        var n = 0
        while (next != null && n++ < MAX_PAGES) {
            val page = ChannelTabInfo.getMoreItems(service, tab, next)
            items += page.items
            next = page.nextPage
        }
        items.filterIsInstance<PlaylistInfoItem>()
            .map { PlaylistStub(it.url, it.name, it.streamCount, it.bestThumb()) }
            .distinctBy { it.url }
            .also { write("playlists.json", ListSerializer(PlaylistStub.serializer()), it) }
    }

    suspend fun videos(playlistUrl: String): List<VideoStub> = withContext(Dispatchers.IO) {
        val first = PlaylistInfo.getInfo(service, playlistUrl)
        val items = first.relatedItems.toMutableList()
        var next = first.nextPage
        var n = 0
        while (next != null && n++ < MAX_PAGES) {
            val page = PlaylistInfo.getMoreItems(service, playlistUrl, next)
            items += page.items
            next = page.nextPage
        }
        items.filterIsInstance<StreamInfoItem>().map {
            val id = videoId(it.url)
            VideoStub(id, it.url, it.name, it.duration, thumbUrl(id), it.uploaderName ?: "")
        }.distinctBy { it.id }.also { write("videos_${listKey(playlistUrl)}.json", ListSerializer(VideoStub.serializer()), it) }
    }
}
