@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalTextApi::class)

package app.gollokothon.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.gollokothon.R

// Google Sans Flex, the variable font Podium uses (SIL Open Font License). It has no Bengali glyphs, so
// Bengali text silently falls back to the system font exactly as before.
private fun sans() = FontFamily(Font(R.font.google_sans_flex))

private fun variable(weight: Int, width: Float) = FontFamily(
    Font(
        resId = R.font.google_sans_flex,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight), FontVariation.grade(100), FontVariation.width(width),
        ),
    )
)

private val chunky = variable(500, 115f)
private val veryChunky = variable(700, 180f)
private val display = variable(700, 125f)

private val base = Typography()

val AppTypography = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = sans()),
    displayMedium = base.displayMedium.copy(fontFamily = sans()),
    displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = display),
    displaySmall = base.displaySmall.copy(fontFamily = sans()),
    displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = display),
    headlineLarge = base.headlineLarge.copy(fontFamily = sans()),
    headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontWeight = FontWeight.SemiBold, fontFamily = chunky),
    headlineMedium = base.headlineMedium.copy(fontFamily = sans()),
    headlineMediumEmphasized = base.headlineMediumEmphasized.copy(fontFamily = chunky),
    headlineSmall = base.headlineSmall.copy(fontFamily = sans()),
    titleLarge = base.titleLarge.copy(fontFamily = sans()),
    titleMedium = base.titleMedium.copy(fontFamily = sans()),
    titleMediumEmphasized = base.titleMediumEmphasized.copy(fontFamily = chunky),
    titleSmall = base.titleSmall.copy(fontFamily = sans()),
    titleSmallEmphasized = base.titleSmallEmphasized.copy(fontFamily = chunky),
    bodyLarge = base.bodyLarge.copy(fontFamily = sans()),
    bodyMedium = base.bodyMedium.copy(fontFamily = sans()),
    bodySmall = base.bodySmall.copy(fontFamily = sans()),
    labelLarge = base.labelLarge.copy(fontFamily = sans()),
    labelLargeEmphasized = base.labelLargeEmphasized.copy(fontFamily = veryChunky),
    labelMedium = base.labelMedium.copy(fontFamily = sans()),
    labelSmall = base.labelSmall.copy(fontFamily = sans()),
)
