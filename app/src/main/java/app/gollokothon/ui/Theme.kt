@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.gollokothon.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = AppTypography,
        content = content,
    )
}

/**
 * Re-tints everything inside with a colour scheme generated from the artwork's seed colour
 * (Podium's "artwork colours"). With no seed it leaves the app theme untouched.
 */
@Composable
fun ArtworkTheme(seed: Int?, content: @Composable () -> Unit) {
    if (seed == null) { content(); return }
    com.materialkolor.DynamicMaterialExpressiveTheme(seedColor = androidx.compose.ui.graphics.Color(seed)) {
        // The library theme resets typography; put the app's fonts back.
        androidx.compose.material3.MaterialTheme(typography = AppTypography) { content() }
    }
}

/** The seed colour for some artwork (cached on disk by the view model); null until known or if none. */
@Composable
fun rememberSeed(vm: app.gollokothon.MainViewModel, key: String?, source: Any?): Int? {
    if (key == null) return null
    val seed = androidx.compose.runtime.produceState<Int?>(initialValue = vm.cachedSeed(key), key) {
        value = vm.seedFor(key, source)
    }
    return seed.value
}
