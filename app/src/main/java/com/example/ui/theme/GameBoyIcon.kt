package com.example.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb

private val Bayer4 = intArrayOf(
    0, 8, 2, 10,
    12, 4, 14, 6,
    3, 11, 1, 9,
    15, 7, 13, 5
)

/**
 * Redraws an icon as low-resolution dithered pixel art in the four Game Boy shades, so it matches
 * the theme even inside separate windows (sheets, dialogs) that the screen-wide shader can't reach.
 */
fun ImageBitmap.toGameBoyPixels(shadeColors: List<Color>, grid: Int = 36): ImageBitmap = try {
    val small = Bitmap.createScaledBitmap(asAndroidBitmap(), grid, grid, true)
    val pixels = IntArray(grid * grid)
    small.getPixels(pixels, 0, grid, 0, 0, grid, grid)
    val shades = shadeColors.sortedBy { 0.2126f * it.red + 0.7152f * it.green + 0.0722f * it.blue }.map { it.toArgb() }.toIntArray()
    val bg = 0.94f
    for (i in pixels.indices) {
        val p = pixels[i]
        val a = (p ushr 24) / 255f
        val r = ((p shr 16) and 0xFF) / 255f
        val g = ((p shr 8) and 0xFF) / 255f
        val b = (p and 0xFF) / 255f
        val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) * a + bg * (1f - a)
        val x = i % grid
        val y = i / grid
        val level = luma + (Bayer4[(y % 4) * 4 + (x % 4)] / 16f - 0.5f) * 0.25f
        pixels[i] = when {
            level > 0.75f -> shades[3]
            level > 0.5f -> shades[2]
            level > 0.25f -> shades[1]
            else -> shades[0]
        }
    }
    Bitmap.createBitmap(pixels, grid, grid, Bitmap.Config.ARGB_8888).asImageBitmap()
} catch (e: Exception) {
    this
}
