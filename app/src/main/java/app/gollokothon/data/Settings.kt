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

    private val _theme = MutableStateFlow(prefs.getInt("theme", 0))
    /** 0 = follow the system, 1 = light, 2 = dark. */
    val theme: StateFlow<Int> = _theme.asStateFlow()
    fun setTheme(mode: Int) { prefs.edit().putInt("theme", mode).apply(); _theme.value = mode }

    private val _artwork = MutableStateFlow(prefs.getBoolean("artwork", true))
    /** true = colours follow the artwork of what's playing/browsed; false = plain system (Material You) colours. */
    val artworkColors: StateFlow<Boolean> = _artwork.asStateFlow()
    fun setArtworkColors(on: Boolean) { prefs.edit().putBoolean("artwork", on).apply(); _artwork.value = on }

    fun setCompact(value: Boolean) {
        prefs.edit().putBoolean("compact", value).apply()
        _compact.value = value
    }
}
