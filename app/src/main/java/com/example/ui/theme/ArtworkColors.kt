package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb

/** Accent colors derived from the album art of the currently playing track. */
@Immutable
data class ArtworkColors(
    val accent: Color,
    val secondary: Color
)

object ArtworkColorExtractor {
    private const val SAMPLE_STEP = 4
    private const val HUE_BUCKETS = 12

    /** Picks the two most visually prominent, sufficiently saturated hues from the bitmap. */
    fun extract(image: ImageBitmap): ArtworkColors? {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        runCatching { image.readPixels(pixels, 0, 0, w, h, 0, w) }.getOrElse { return null }

        val weight = FloatArray(HUE_BUCKETS)
        val sumR = FloatArray(HUE_BUCKETS)
        val sumG = FloatArray(HUE_BUCKETS)
        val sumB = FloatArray(HUE_BUCKETS)
        val hsv = FloatArray(3)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = pixels[y * w + x]
                if ((p ushr 24) >= 200) {
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    android.graphics.Color.RGBToHSV(r, g, b, hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    if (s >= 0.25f && v >= 0.2f) {
                        val bucket = ((hsv[0] / 360f) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
                        val wgt = s * v
                        weight[bucket] += wgt
                        sumR[bucket] += r * wgt
                        sumG[bucket] += g * wgt
                        sumB[bucket] += b * wgt
                    }
                }
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }

        val ranked = weight.indices.filter { weight[it] > 0f }.sortedByDescending { weight[it] }
        if (ranked.isEmpty()) return null

        fun bucketColor(i: Int): Color {
            val r = (sumR[i] / weight[i]).toInt()
            val g = (sumG[i] / weight[i]).toInt()
            val b = (sumB[i] / weight[i]).toInt()
            return readable(Color(r, g, b))
        }

        val primary = bucketColor(ranked.first())
        val secondary = ranked.drop(1).firstOrNull()?.let(::bucketColor) ?: primary
        return ArtworkColors(accent = primary, secondary = secondary)
    }

    // Keeps accents bright enough to read on the dark surfaces.
    private fun readable(color: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] = hsv[1].coerceIn(0.35f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.7f, 0.95f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}
