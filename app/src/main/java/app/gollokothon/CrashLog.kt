package app.gollokothon

import android.content.Context
import java.io.File
import java.util.Date

/** Saves the last uncaught exception so the app can show it (and offer to copy it) on next launch. */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last-crash.txt")

    fun install(ctx: Context) {
        val f = file(ctx)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { f.writeText("${Date()}\nthread: ${t.name}\n\n" + e.stackTraceToString().take(8000)) }
            previous?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? = runCatching { file(ctx).takeIf { it.exists() }?.readText() }.getOrNull()
    fun clear(ctx: Context) { runCatching { file(ctx).delete() } }
}
