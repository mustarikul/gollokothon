package app.gollokothon.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** GitHub repository the app updates itself from (owner/name). */
const val UPDATE_REPO = "mustarikul/golpokothon"

data class ReleaseInfo(
    val version: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: ReleaseInfo) : UpdateState
    data class Downloading(val info: ReleaseInfo, val progress: Float?) : UpdateState
    data class Installing(val info: ReleaseInfo) : UpdateState
    data class NeedsPermission(val info: ReleaseInfo) : UpdateState
    data class Failed(val info: ReleaseInfo?, val message: String) : UpdateState
}

@Serializable
private data class GhAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long = 0,
)

@Serializable
private data class GhRelease(
    @SerialName("tag_name") val tag: String,
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val page: String = "",
    val assets: List<GhAsset> = emptyList(),
)

/**
 * Checks the repo's latest GitHub release, downloads its APK and installs it in-app through
 * PackageInstaller (the system only asks for one confirmation; the very first time you also have to
 * allow "install unknown apps" for this app).
 */
class Updater(private val ctx: Context, private val http: OkHttpClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val json = Json { ignoreUnknownKeys = true }
    private var last: ReleaseInfo? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val currentVersion: String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    init {
        scope.launch {
            results.collect { (status, message) ->
                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> Unit   // the system replaces and restarts the app
                    PackageInstaller.STATUS_FAILURE_ABORTED ->
                        _state.value = UpdateState.Failed(last, "Installation was cancelled.")
                    else -> _state.value = UpdateState.Failed(last, message ?: "Installation failed.")
                }
            }
        }
        runCatching { File(ctx.cacheDir, "update").deleteRecursively() }
    }

    private fun newer(remote: String, local: String): Boolean {
        fun parts(v: String) = Regex("[0-9]+").findAll(v).map { it.value.toInt() }.toList()
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Asks GitHub for the latest release. */
    suspend fun checkForUpdate() {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        _state.value = UpdateState.Checking
        _state.value = try {
            val rel = withContext(Dispatchers.IO) {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$UPDATE_REPO/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", USER_AGENT)
                    .build()
                http.newCall(req).execute().use { r ->
                    if (r.code == 404) return@use null   // no release published yet
                    check(r.isSuccessful) { "GitHub answered ${r.code}" }
                    json.decodeFromString(GhRelease.serializer(), r.body.string())
                }
            }
            val apk = rel?.assets?.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            if (rel == null || apk == null || !newer(rel.tag, currentVersion)) UpdateState.UpToDate
            else {
                val info = ReleaseInfo(
                    version = rel.tag.removePrefix("v"),
                    title = rel.name?.takeIf { it.isNotBlank() } ?: rel.tag,
                    notes = rel.body.orEmpty().trim(),
                    apkUrl = apk.url, sizeBytes = apk.size, pageUrl = rel.page,
                )
                last = info
                UpdateState.Available(info)
            }
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            UpdateState.Failed(null, friendlyError(t))
        }
    }

    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Downloads the APK (progress is published) and hands it to the system installer. */
    fun install(info: ReleaseInfo) {
        if (!canInstall()) { _state.value = UpdateState.NeedsPermission(info); return }
        last = info
        scope.launch {
            try {
                _state.value = UpdateState.Downloading(info, null)
                val file = withContext(Dispatchers.IO) { download(info) }
                _state.value = UpdateState.Installing(info)
                withContext(Dispatchers.IO) { commit(file) }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                _state.value = UpdateState.Failed(info, friendlyError(t))
            }
        }
    }

    fun reset() { if (_state.value !is UpdateState.Downloading && _state.value !is UpdateState.Installing) _state.value = UpdateState.Idle }

    private fun download(info: ReleaseInfo): File {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        val file = File(dir, "golpokothon-${info.version}.apk")
        val req = Request.Builder().url(info.apkUrl).header("User-Agent", USER_AGENT).build()
        http.newCall(req).execute().use { r ->
            check(r.isSuccessful) { "Download failed (${r.code})" }
            val total = r.body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            var done = 0L
            var shown = -1
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != shown) { shown = pct; _state.value = UpdateState.Downloading(info, pct / 100f) }
                        }
                    }
                }
            }
        }
        return file
    }

    private fun commit(file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("golpokothon.apk", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(ctx, InstallReceiver::class.java).setPackage(ctx.packageName)
            val pending = PendingIntent.getBroadcast(
                ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    companion object {
        internal val results = MutableSharedFlow<Pair<Int, String?>>(extraBufferCapacity = 8)
    }
}

/** Receives the installer's progress: asks the user to confirm when the system needs that, reports failures. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(it)
            }
            return
        }
        Updater.results.tryEmit(status to intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
