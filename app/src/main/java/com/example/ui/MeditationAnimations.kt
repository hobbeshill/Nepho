package com.example.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Ambient layers drawn behind the meditation pond's touch ripples. */

internal enum class BreathStage { IN, HOLD, OUT }

internal data class BreathState(val stage: BreathStage, val expansion: Float)

private const val BREATH_IN_SECONDS = 4f
private const val BREATH_HOLD_SECONDS = 2f
private const val BREATH_OUT_SECONDS = 6f
private const val BREATH_CYCLE_SECONDS = BREATH_IN_SECONDS + BREATH_HOLD_SECONDS + BREATH_OUT_SECONDS

/** Eased 4-2-6 breathing cycle: [BreathState.expansion] runs 0 (empty) to 1 (full). */
internal fun breathStateAt(seconds: Float): BreathState {
    val t = seconds.mod(BREATH_CYCLE_SECONDS)
    fun ease(x: Float) = (1f - cos(x.coerceIn(0f, 1f) * PI.toFloat())) / 2f
    return when {
        t < BREATH_IN_SECONDS -> BreathState(BreathStage.IN, ease(t / BREATH_IN_SECONDS))
        t < BREATH_IN_SECONDS + BREATH_HOLD_SECONDS -> BreathState(BreathStage.HOLD, 1f)
        else -> BreathState(
            BreathStage.OUT,
            1f - ease((t - BREATH_IN_SECONDS - BREATH_HOLD_SECONDS) / BREATH_OUT_SECONDS)
        )
    }
}

internal class Star(val x: Float, val y: Float, val size: Float, val speed: Float, val phase: Float)

internal class Firefly(
    val x: Float,
    val y: Float,
    val driftX: Float,
    val driftY: Float,
    val speed: Float,
    val phase: Float,
    val size: Float
)

internal fun makeStars(count: Int, seed: Int = 7): List<Star> {
    val random = Random(seed)
    return List(count) {
        Star(
            x = random.nextFloat(),
            y = random.nextFloat() * 0.6f,
            size = 0.5f + random.nextFloat() * 1.3f,
            speed = 0.3f + random.nextFloat() * 0.9f,
            phase = random.nextFloat() * 2f * PI.toFloat()
        )
    }
}

internal fun makeFireflies(count: Int, seed: Int = 11): List<Firefly> {
    val random = Random(seed)
    return List(count) {
        Firefly(
            x = random.nextFloat(),
            y = 0.35f + random.nextFloat() * 0.65f,
            driftX = 0.03f + random.nextFloat() * 0.05f,
            driftY = 0.02f + random.nextFloat() * 0.04f,
            speed = 0.08f + random.nextFloat() * 0.12f,
            phase = random.nextFloat() * 2f * PI.toFloat(),
            size = 1.6f + random.nextFloat() * 2f
        )
    }
}

/** Gently twinkling stars in the upper sky. */
internal fun DrawScope.drawTwinklingStars(stars: List<Star>, seconds: Float, color: Color) {
    for (star in stars) {
        val twinkle = 0.5f + 0.5f * sin(seconds * star.speed + star.phase)
        val alpha = 0.12f + 0.5f * twinkle * twinkle
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = star.size * (0.8f + 0.5f * twinkle) * density,
            center = Offset(star.x * size.width, star.y * size.height)
        )
    }
}

/** Slow, translucent aurora ribbons that sway across the top of the sky. */
internal fun DrawScope.drawAuroraRibbons(seconds: Float, colors: List<Color>) {
    val segments = 18
    colors.forEachIndexed { band, color ->
        val baseY = size.height * (0.12f + 0.07f * band)
        val thickness = size.height * (0.10f + 0.02f * band)
        val shift = band * 1.7f
        for (s in 0 until segments) {
            val u = s / (segments - 1f)
            val x = u * size.width
            val wave = sin(u * 5f + seconds * 0.11f + shift) * 0.5f +
                sin(u * 9f - seconds * 0.07f + shift * 2f) * 0.5f
            val y = baseY + wave * size.height * 0.035f
            // Brightness drifts along the ribbon so it appears to ripple like a curtain
            val shimmer = 0.5f + 0.5f * sin(u * 7f - seconds * 0.22f + shift)
            val alpha = (0.022f + 0.05f * shimmer) * edgeFade(u)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, color.copy(alpha = alpha), Color.Transparent),
                    startY = y - thickness,
                    endY = y + thickness
                ),
                topLeft = Offset(x, y - thickness),
                size = Size(size.width / segments + 1f, thickness * 2f)
            )
        }
    }
}

private fun edgeFade(u: Float): Float = (sin(u * PI.toFloat())).coerceIn(0f, 1f)

/** Soft glowing motes that drift lazily over the water and pulse on their own rhythm. */
internal fun DrawScope.drawFireflies(fireflies: List<Firefly>, seconds: Float, color: Color) {
    for (fly in fireflies) {
        val t = seconds * fly.speed + fly.phase
        val x = (fly.x + sin(t) * fly.driftX + sin(t * 0.37f) * fly.driftX).mod(1f)
        val y = fly.y + cos(t * 0.8f) * fly.driftY
        val pulse = 0.5f + 0.5f * sin(seconds * (0.5f + fly.speed * 3f) + fly.phase * 3f)
        val glow = (0.15f + 0.85f * pulse * pulse)
        val center = Offset(x * size.width, y * size.height)
        val radius = fly.size * density * 5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.28f * glow), Color.Transparent),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
        drawCircle(
            color = color.copy(alpha = 0.75f * glow),
            radius = fly.size * density * 0.6f,
            center = center
        )
    }
}

/**
 * A breathing guide at the heart of the pond: concentric petals and a halo expand on the
 * inhale and settle on the exhale, pacing slow breaths without any instruction text.
 */
internal fun DrawScope.drawBreathingOrb(
    center: Offset,
    breath: BreathState,
    glow: Color,
    mist: Color
) {
    val base = size.minDimension * 0.11f
    val e = breath.expansion
    val orbRadius = base * (0.8f + 0.7f * e)

    // Outer halo
    val haloRadius = orbRadius * 3.2f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(mist.copy(alpha = 0.10f + 0.12f * e), Color.Transparent),
            center = center,
            radius = haloRadius
        ),
        radius = haloRadius,
        center = center
    )

    // Opening lotus-like rings, each trailing the one before it
    for (ring in 0 until 3) {
        val lag = (e - ring * 0.08f).coerceIn(0f, 1f)
        val radius = orbRadius * (1.25f + 0.35f * ring) * (0.85f + 0.3f * lag)
        drawCircle(
            color = glow.copy(alpha = (0.10f + 0.22f * lag) / (1f + ring * 0.6f)),
            radius = radius,
            center = center,
            style = Stroke(width = 1.2f * density)
        )
    }

    // Luminous core
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glow.copy(alpha = 0.30f + 0.25f * e), mist.copy(alpha = 0.08f), Color.Transparent),
            center = center,
            radius = orbRadius
        ),
        radius = orbRadius,
        center = center
    )
}
