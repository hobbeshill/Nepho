package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.data.local.CalmVisualPrefs

@Immutable
data class NephoPalette(
    val isCalmMode: Boolean,
    val background: Color,
    val surface: Color,
    val elevatedSurface: Color,
    val highSurface: Color,
    val border: Color,
    val accent: Color,
    val accentContainer: Color,
    val secondaryAccent: Color,
    val secondaryContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val emerald: Color,
    val emeraldContainer: Color,
    val crimson: Color,
    val crimsonContainer: Color,
    val calmBlue: Color = CalmGlowBlue,
    val calmBlueBright: Color = CalmGlowBlueBright,
    val calmBlueDeep: Color = CalmGlowBlueDeep,
    val calmBlueSurface: Color = CalmGlowBlueSurface
) {
    fun accentForApp(appAccent: Color): Color = if (isCalmMode) accent else appAccent
}

private val BlackWhitePalette = NephoPalette(
    isCalmMode = true,
    background = Color.Black,
    surface = Color.Black,
    elevatedSurface = Color.Black,
    highSurface = Color(0xFF111111),
    border = Color.White,
    accent = Color.White,
    accentContainer = Color(0xFF1A1A1A),
    secondaryAccent = Color(0xFFBDBDBD),
    secondaryContainer = Color(0xFF1A1A1A),
    amber = Color.White,
    amberContainer = Color(0xFF1A1A1A),
    emerald = Color.White,
    emeraldContainer = Color(0xFF1A1A1A),
    crimson = Color.White,
    crimsonContainer = Color(0xFF1A1A1A),
    calmBlue = Color.White,
    calmBlueBright = Color.White,
    calmBlueDeep = Color.Black,
    calmBlueSurface = Color.Black
)

private val BlackWhiteColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1A1A1A),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1A1A1A),
    onSecondaryContainer = Color.White,
    tertiary = Color.White,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF1A1A1A),
    onTertiaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF111111),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color(0xFF111111),
    outline = Color.White,
    outlineVariant = Color(0xFF4D4D4D),
    error = Color.White,
    onError = Color.Black,
    errorContainer = Color(0xFF1A1A1A),
    onErrorContainer = Color.White
)

val LocalCalmVisualPrefs = staticCompositionLocalOf { CalmVisualPrefs() }
val LocalNephoPalette = staticCompositionLocalOf { BlackWhitePalette }

/** Reusable desaturation ColorFilter for calm monochrome app icons. */
val MonochromeIconColorFilter: ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0f)
    }
)

@Composable
fun NephoTheme(
    calmPrefs: CalmVisualPrefs = CalmVisualPrefs(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalCalmVisualPrefs provides calmPrefs.copy(monochromeIcons = true),
        LocalNephoPalette provides BlackWhitePalette
    ) {
        MaterialTheme(
            colorScheme = BlackWhiteColorScheme,
            typography = PulseTypography,
            content = content
        )
    }
}
