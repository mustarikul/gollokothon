package app.gollokothon

import android.app.Application
import app.gollokothon.data.Downloads
import app.gollokothon.data.Library
import app.gollokothon.data.NewPipeDownloader
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.TimeUnit

class GApp : Application() {
    lateinit var http: OkHttpClient
    lateinit var library: Library
    lateinit var downloads: Downloads

    override fun onCreate() {
        super.onCreate()
        http = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        NewPipe.init(NewPipeDownloader(http), Localization("en", "US"), ContentCountry("BD"))
        library = Library(this)
        downloads = Downloads(library, http)
    }
}
