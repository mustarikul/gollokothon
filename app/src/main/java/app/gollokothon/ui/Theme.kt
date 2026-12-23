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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalContext

/** Whether the app is currently dark (the Theme setting, or the system), and whether artwork colours are on. */
val LocalAppDark = staticCompositionLocalOf { false }
val LocalArtworkColors = staticCompositionLocalOf { true }

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val settings = (ctx.applicationContext as app.gollokothon.GApp).settings
    val mode by settings.theme.collectAsState()
    val artwork by settings.artworkColors.collectAsState()
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }
    CompositionLocalProvider(LocalAppDark provides dark, LocalArtworkColors provides artwork) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            content = content,
        )
    }
}

/**
 * Re-tints everything inside with a colour scheme generated from the artwork's seed colour
 * (Podium's "artwork colours"). With no seed it leaves the app theme untouched.
 */
@Composable
fun ArtworkTheme(seed: Int?, content: @Composable () -> Unit) {
    if (seed == null || !LocalArtworkColors.current) { content(); return }
    com.materialkolor.DynamicMaterialExpressiveTheme(
        seedColor = androidx.compose.ui.graphics.Color(seed),
        isDark = LocalAppDark.current,
    ) {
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
