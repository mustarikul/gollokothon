package app.gollokothon.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _compact = MutableStateFlow(prefs.getBoolean("compact", false))

    /** false = YouTube's best audio (default); true = smaller Opus stream for new downloads. */
    val compact: StateFlow<Boolean> = _compact.asStateFlow()

    fun setCompact(value: Boolean) {
        prefs.edit().putBoolean("compact", value).apply()
        _compact.value = value
    }
}
