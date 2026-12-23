package app.gollokothon

import android.app.Application
import app.gollokothon.data.BundledCaptions
import app.gollokothon.data.CaptionIndex
import app.gollokothon.data.Downloads
import app.gollokothon.data.Library
import app.gollokothon.data.NewPipeDownloader
import app.gollokothon.data.Settings
import app.gollokothon.data.USER_AGENT
import app.gollokothon.data.YouTubeRepo
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.TimeUnit

class GApp : Application(), SingletonImageLoader.Factory {
    lateinit var http: OkHttpClient
    lateinit var library: Library
    lateinit var downloads: Downloads
    lateinit var captionIndex: CaptionIndex
    lateinit var settings: Settings
    lateinit var bundled: BundledCaptions
    lateinit var updater: app.gollokothon.data.Updater

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        http = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        NewPipe.init(NewPipeDownloader(http), Localization("en", "US"), ContentCountry("BD"))
        YouTubeRepo.init(filesDir)
        library = Library(this)
        captionIndex = CaptionIndex(this)
        settings = Settings(this)
        bundled = BundledCaptions(this)
        updater = app.gollokothon.data.Updater(this, http)
        downloads = Downloads(library, http, captionIndex, bundled) { settings.compact.value }
        downloads.repairThumbs()
        downloads.applyBundled()
    }

    /** Thumbnails: persistent 150 MB disk cache, browser UA, and retries on 429/5xx. */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val client = http.newBuilder().addInterceptor(Interceptor { chain ->
            val req = chain.request().newBuilder().header("User-Agent", USER_AGENT).build()
            var resp = chain.proceed(req)
            var tries = 0
            while (!resp.isSuccessful && (resp.code == 429 || resp.code >= 500) && tries < 2) {
                resp.close()
                Thread.sleep(400L * (tries + 1))
                resp = chain.proceed(req)
                tries++
            }
            resp
        }).build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images").toOkioPath())
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
