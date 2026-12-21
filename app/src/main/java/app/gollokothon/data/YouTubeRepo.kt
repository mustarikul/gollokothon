package app.gollokothon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem

object YouTubeRepo {
    const val CHANNEL_URL = "https://www.youtube.com/@kollol2.0"
    private const val MAX_PAGES = 15
    private val service get() = ServiceList.YouTube

    private fun InfoItem.bestThumb() = thumbnails.maxByOrNull { it.height }?.url

    private fun videoId(url: String): String =
        Regex("[?&]v=([\\w-]{6,})").find(url)?.groupValues?.get(1) ?: url.substringAfterLast('/')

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
        items.filterIsInstance<PlaylistInfoItem>().map {
            PlaylistStub(it.url, it.name, it.streamCount, it.bestThumb())
        }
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
            VideoStub(videoId(it.url), it.url, it.name, it.duration, it.bestThumb(), it.uploaderName ?: "")
        }
    }
}
