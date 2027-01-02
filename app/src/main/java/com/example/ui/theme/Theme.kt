package com.example.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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

/** Album art saturation: 0 = black and white, 1 = full color. */
fun albumArtColorFilter(amount: Float): ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(amount.coerceIn(0f, 1f)) })

/** Reusable desaturation ColorFilter for calm monochrome app icons. */
val MonochromeIconColorFilter: ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0f)
    }
)

// Four-shade palette of the original unlit DMG Game Boy screen.
private val GameBoyLightestBase = Color(0xFFE0F8D0)
private val GameBoyLightBase = Color(0xFF88C070)
private val GameBoyDarkBase = Color(0xFF346856)
private val GameBoyDarkestBase = Color(0xFF081820)

const val GAME_BOY_MIN_BRIGHTNESS = 0.3f
const val GAME_BOY_DEFAULT_BRIGHTNESS = 0.65f

/** The unlit DMG shades dimmed by [brightness] (1 = full palette), darkest to lightest. */
fun gameBoyShades(
    brightness: Float,
    bgColor: Float = GAME_BOY_CLASSIC_COLOR,
    inkColor: Float = GAME_BOY_CLASSIC_COLOR
): List<Color> {
    val b = brightness.coerceIn(GAME_BOY_MIN_BRIGHTNESS, 1f)
    val base = if (bgColor < 0f && inkColor < 0f) {
        listOf(GameBoyDarkestBase, GameBoyDarkBase, GameBoyLightBase, GameBoyLightestBase)
    } else {
        val bg = if (bgColor < 0f) GameBoyLightestBase else gameBoySpectrumColor(bgColor, 0.55f)
        val ink = if (inkColor < 0f) GameBoyDarkestBase else gameBoySpectrumColor(inkColor, 1f)
        // Darkest (ink) to lightest (background), evenly blended.
        listOf(ink, lerp(ink, bg, 1f / 3f), lerp(ink, bg, 2f / 3f), bg)
    }
    return base.map { Color(it.red * b, it.green * b, it.blue * b) }
}

/** Slider position to color: black at 0, a full hue sweep through the middle, white at 1. */
fun gameBoySpectrumColor(t: Float, saturation: Float): Color {
    val p = t.coerceIn(0f, 1f)
    return when {
        p < 0.04f -> Color.Black
        p > 0.96f -> Color.White
        else -> Color.hsv((p - 0.04f) / 0.92f * 330f, saturation, 0.95f)
    }
}

const val GAME_BOY_CLASSIC_COLOR = -1f

private fun gameBoyPalette(brightness: Float, bg: Float, ink: Float): NephoPalette {
    val (GameBoyDarkest, GameBoyDark, GameBoyLight, GameBoyLightest) = gameBoyShades(brightness, bg, ink)
    return NephoPalette(
    isCalmMode = true,
    background = GameBoyLightest,
    surface = GameBoyLightest,
    elevatedSurface = GameBoyLight,
    highSurface = GameBoyLight,
    border = GameBoyDarkest,
    accent = GameBoyDarkest,
    accentContainer = GameBoyLight,
    secondaryAccent = GameBoyDark,
    secondaryContainer = GameBoyLight,
    amber = GameBoyDarkest,
    amberContainer = GameBoyLight,
    emerald = GameBoyDarkest,
    emeraldContainer = GameBoyLight,
    crimson = GameBoyDarkest,
    crimsonContainer = GameBoyLight,
    calmBlue = GameBoyDarkest,
    calmBlueBright = GameBoyDarkest,
    calmBlueDeep = GameBoyDarkest,
    calmBlueSurface = GameBoyLight
    )
}

private fun gameBoyColorScheme(brightness: Float, bg: Float, ink: Float): androidx.compose.material3.ColorScheme {
    val (GameBoyDarkest, GameBoyDark, GameBoyLight, GameBoyLightest) = gameBoyShades(brightness, bg, ink)
    return lightColorScheme(
    primary = GameBoyDarkest,
    onPrimary = GameBoyLightest,
    primaryContainer = GameBoyLight,
    onPrimaryContainer = GameBoyDarkest,
    secondary = GameBoyDark,
    onSecondary = GameBoyLightest,
    secondaryContainer = GameBoyLight,
    onSecondaryContainer = GameBoyDarkest,
    tertiary = GameBoyDark,
    onTertiary = GameBoyLightest,
    tertiaryContainer = GameBoyLight,
    onTertiaryContainer = GameBoyDarkest,
    background = GameBoyLightest,
    onBackground = GameBoyDarkest,
    surface = GameBoyLightest,
    onSurface = GameBoyDarkest,
    surfaceVariant = GameBoyLight,
    onSurfaceVariant = GameBoyDarkest,
    surfaceContainerLowest = GameBoyLightest,
    surfaceContainerLow = GameBoyLightest,
    surfaceContainer = GameBoyLightest,
    surfaceContainerHigh = GameBoyLight,
    surfaceContainerHighest = GameBoyLight,
    outline = GameBoyDarkest,
    outlineVariant = GameBoyDark,
    error = GameBoyDarkest,
    onError = GameBoyLightest,
    errorContainer = GameBoyLight,
    onErrorContainer = GameBoyDarkest
    )
}

val PixelFontFamily = FontFamily(Font(R.font.press_start_2p, FontWeight.Normal))

private val GameBoyShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

private fun TextUnit.scaled(factor: Float): TextUnit = if (isSpecified) this * factor else this

private fun Typography.toPixelTypography(): Typography {
    fun androidx.compose.ui.text.TextStyle.pixel() = copy(
        fontFamily = PixelFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = fontSize.scaled(0.85f),
        lineHeight = lineHeight.scaled(1.1f),
        letterSpacing = 0.sp
    )
    return copy(
        displayLarge = displayLarge.pixel(), displayMedium = displayMedium.pixel(),
        displaySmall = displaySmall.pixel(), headlineLarge = headlineLarge.pixel(),
        headlineMedium = headlineMedium.pixel(), headlineSmall = headlineSmall.pixel(),
        titleLarge = titleLarge.pixel(), titleMedium = titleMedium.pixel(),
        titleSmall = titleSmall.pixel(), bodyLarge = bodyLarge.pixel(),
        bodyMedium = bodyMedium.pixel(), bodySmall = bodySmall.pixel(),
        labelLarge = labelLarge.pixel(), labelMedium = labelMedium.pixel(),
        labelSmall = labelSmall.pixel()
    )
}

private val GameBoyTypography = PulseTypography.toPixelTypography()

// Snaps the screen to a coarse pixel grid and maps every pixel to one of the four DMG shades.
private const val GAME_BOY_SHADER = """
uniform shader content;
uniform float cell;
uniform half3 c0;
uniform half3 c1;
uniform half3 c2;
uniform half3 c3;
half4 main(float2 coord) {
    float2 snapped = (floor(coord / cell) + 0.5) * cell;
    half4 src = content.eval(snapped);
    // Flat palette pixels already are one of the four shades (in any light/dark order); keep them exact.
    if (distance(src.rgb, c0) < 0.03) return half4(c0, 1.0);
    if (distance(src.rgb, c1) < 0.03) return half4(c1, 1.0);
    if (distance(src.rgb, c2) < 0.03) return half4(c2, 1.0);
    if (distance(src.rgb, c3) < 0.03) return half4(c3, 1.0);
    half l = dot(src.rgb, half3(0.2126, 0.7152, 0.0722));
    // 2x2 ordered dither (+/-0.075) turns photo and album-art gradients into shaded pixel patterns
    // while leaving flat palette colors untouched.
    float2 g = floor(coord / cell);
    float b = mod(g.x, 2.0) + 2.0 * mod(g.y, 2.0);
    float t = (b < 0.5 ? 0.0 : (b < 1.5 ? 2.0 : (b < 2.5 ? 3.0 : 1.0))) / 4.0 + 0.125;
    l += half((t - 0.5) * 0.2);
    half3 outc = l > 0.81 ? c0 : (l > 0.52 ? c1 : (l > 0.21 ? c2 : c3));
    return half4(outc, 1.0);
}
"""

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun gameBoyRenderEffect(cellPx: Float, shades: List<Color>): androidx.compose.ui.graphics.RenderEffect {
    val shader = RuntimeShader(GAME_BOY_SHADER)
    shader.setFloatUniform("cell", cellPx)
    // The shader's c0..c3 run from highest to lowest luminance (artwork is quantized by luma).
    val byLuma = shades.sortedByDescending { 0.2126f * it.red + 0.7152f * it.green + 0.0722f * it.blue }
    byLuma.forEachIndexed { i, c ->
        val name = "c$i"
        shader.setFloatUniform(name, c.red, c.green, c.blue)
    }
    return android.graphics.RenderEffect
        .createRuntimeShaderEffect(shader, "content")
        .asComposeRenderEffect()
}

private fun Modifier.gameBoyScreen(cellPx: Float, shades: List<Color>): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        graphicsLayer {
            renderEffect = gameBoyRenderEffect(cellPx, shades)
        }
    } else {
        this
    }

@Composable
fun NephoTheme(
    calmPrefs: CalmVisualPrefs = CalmVisualPrefs(),
    content: @Composable () -> Unit
) {
    val gameBoy = calmPrefs.gameBoyMode
    val brightness = calmPrefs.gameBoyBrightness
    val bgColor = calmPrefs.gameBoyBgColor
    val inkColor = calmPrefs.gameBoyInkColor
    val gbPalette = remember(brightness, bgColor, inkColor) { gameBoyPalette(brightness, bgColor, inkColor) }
    val gbScheme = remember(brightness, bgColor, inkColor) { gameBoyColorScheme(brightness, bgColor, inkColor) }
    val gbShades = remember(brightness, bgColor, inkColor) { gameBoyShades(brightness, bgColor, inkColor) }
    CompositionLocalProvider(
        LocalCalmVisualPrefs provides calmPrefs.copy(monochromeIcons = true),
        LocalNephoPalette provides if (gameBoy) gbPalette else BlackWhitePalette
    ) {
        MaterialTheme(
            colorScheme = if (gameBoy) gbScheme else BlackWhiteColorScheme,
            typography = if (gameBoy) GameBoyTypography else PulseTypography,
            shapes = if (gameBoy) GameBoyShapes else Shapes()
        ) {
            if (gameBoy) {
                val cellPx = with(LocalDensity.current) { 1.dp.toPx() }
                Box(Modifier.fillMaxSize().gameBoyScreen(cellPx, gbShades)) { content() }
            } else {
                content()
            }
        }
    }
}
