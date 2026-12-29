package com.example.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.awaitCancellation
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.local.CalmAnimationPace
import com.example.data.local.CalmBackdropStyle
import com.example.data.local.CalmGlowIntensity
import com.example.data.local.CalmLightingStyle
import com.example.data.local.CalmVisualPrefs
import com.example.ui.theme.LocalCalmVisualPrefs
import com.example.ui.theme.LocalNephoPalette
import com.example.ui.theme.NephoPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure deterministic timing and luminance spec derived from [CalmVisualPrefs],
 * keeping lighting pace and glow math easy to verify in JVM unit tests.
 */
@Immutable
internal data class CalmLightingTiming(
    val breathDurationMs: Int,
    val sweepDurationMs: Int,
    val driftDurationMs: Int,
    val transitionDurationMs: Int,
    val glowScale: Float,
    val particleSpeedScale: Float,
    val isMotionEnabled: Boolean
) {
    companion object {
        fun from(prefs: CalmVisualPrefs): CalmLightingTiming {
            val glowScale = when (prefs.glowIntensity) {
                CalmGlowIntensity.WHISPER -> 0.68f
                CalmGlowIntensity.BALANCED -> 1.0f
                CalmGlowIntensity.RADIANT -> 1.44f
            }
            return when (prefs.animationPace) {
                CalmAnimationPace.DRIFT -> CalmLightingTiming(
                    breathDurationMs = 5_800,
                    sweepDurationMs = 8_000,
                    driftDurationMs = 14_000,
                    transitionDurationMs = 460,
                    glowScale = glowScale,
                    particleSpeedScale = 0.62f,
                    isMotionEnabled = true
                )
                CalmAnimationPace.SERENE -> CalmLightingTiming(
                    breathDurationMs = 3_800,
                    sweepDurationMs = 5_200,
                    driftDurationMs = 9_600,
                    transitionDurationMs = 320,
                    glowScale = glowScale,
                    particleSpeedScale = 1.0f,
                    isMotionEnabled = true
                )
                CalmAnimationPace.FLOW -> CalmLightingTiming(
                    breathDurationMs = 2_600,
                    sweepDurationMs = 3_600,
                    driftDurationMs = 6_800,
                    transitionDurationMs = 210,
                    glowScale = glowScale,
                    particleSpeedScale = 1.48f,
                    isMotionEnabled = true
                )
                CalmAnimationPace.STILL -> CalmLightingTiming(
                    breathDurationMs = 0,
                    sweepDurationMs = 0,
                    driftDurationMs = 0,
                    transitionDurationMs = 0,
                    glowScale = glowScale,
                    particleSpeedScale = 0f,
                    isMotionEnabled = false
                )
            }
        }
    }
}

/**
 * Pure monotonic phase snapshot computed from wall-clock elapsed milliseconds so calm
 * animations stay fluid on real devices even when Android's global animator scale is 0x.
 */
@Immutable
internal data class CalmWavePhases(
    val breath: Float,
    val sweep: Float,
    val drift: Float
)

internal fun computeCalmWavePhases(
    elapsedMillis: Long,
    timing: CalmLightingTiming
): CalmWavePhases {
    if (!timing.isMotionEnabled || timing.breathDurationMs <= 0 || timing.sweepDurationMs <= 0 || timing.driftDurationMs <= 0) {
        return CalmWavePhases(breath = 0.55f, sweep = 0.25f, drift = 0.35f)
    }
    val safeElapsed = elapsedMillis.coerceAtLeast(0L).toDouble()
    // Full cosine cycle (0 -> 1 -> 0) spans 2 * durationMs (matching Reverse infiniteRepeatable)
    val breathAngle = (safeElapsed / (timing.breathDurationMs.toDouble() * 2.0)) * (2.0 * PI)
    val breath = (0.5 - 0.5 * cos(breathAngle)).toFloat().coerceIn(0f, 1f)

    val sweepMod = (elapsedMillis.coerceAtLeast(0L) % timing.sweepDurationMs.toLong()).toFloat()
    val sweep = (sweepMod / timing.sweepDurationMs.toFloat()).coerceIn(0f, 1f)

    val driftAngle = (safeElapsed / (timing.driftDurationMs.toDouble() * 2.0)) * (2.0 * PI)
    val drift = (0.5 - 0.5 * cos(driftAngle)).toFloat().coerceIn(0f, 1f)

    return CalmWavePhases(breath = breath, sweep = sweep, drift = drift)
}

/**
 * Specification for a single drifting starlight or soft bokeh orb.
 */
@Immutable
internal data class StarlightMoteSpec(
    val seedX: Float,
    val seedY: Float,
    val radiusDp: Float,
    val verticalSpeedPerSec: Float,
    val swayAmplitude: Float,
    val swayRadiansPerSec: Float,
    val phaseOffset: Float,
    val isSoftBokeh: Boolean,
    val colorVariant: Int
)

/**
 * Computed draw-frame position and luminance for a single starlight mote.
 */
@Immutable
internal data class StarlightMoteFrame(
    val normalizedX: Float,
    val normalizedY: Float,
    val alpha: Float,
    val radiusScale: Float
)

internal object StarlightField {
    /**
     * 26 deterministic motes: 10 larger ultra-soft translucent bokeh orbs layered behind
     * 16 crisp starlight pinpoints for subtle nocturnal depth.
     */
    val motes: List<StarlightMoteSpec> by lazy { handPlacedMotes + generatedMotes() }

    /** Deterministic extra layers: far/near bokeh for parallax depth plus a dense field of fine stars. */
    private fun generatedMotes(): List<StarlightMoteSpec> {
        var seed = 0x9E3779B1L
        fun next(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            return (seed % 10_000L) / 10_000f
        }
        val extra = ArrayList<StarlightMoteSpec>()
        // Large, slow, near-camera bokeh and small, faint, distant bokeh
        repeat(10) {
            extra += StarlightMoteSpec(next(), next(), 34f + next() * 26f, 0.006f + next() * 0.005f,
                0.03f + next() * 0.02f, 0.18f + next() * 0.12f, next() * 6.28f, true, it % 5)
        }
        repeat(14) {
            extra += StarlightMoteSpec(next(), next(), 10f + next() * 10f, 0.010f + next() * 0.008f,
                0.02f + next() * 0.02f, 0.25f + next() * 0.2f, next() * 6.28f, true, (it + 2) % 5)
        }
        // Fine stars with varied twinkle speeds
        repeat(34) {
            extra += StarlightMoteSpec(next(), next(), 1.6f + next() * 2.4f, 0.012f + next() * 0.014f,
                0.012f + next() * 0.012f, 0.4f + next() * 0.3f, next() * 6.28f, false, it % 5)
        }
        return extra
    }

    private val handPlacedMotes: List<StarlightMoteSpec> = listOf(
        // Soft bokeh orbs (background depth)
        StarlightMoteSpec(0.12f, 0.18f, 24f, 0.011f, 0.032f, 0.34f, 0.4f, true, 0),
        StarlightMoteSpec(0.84f, 0.24f, 28f, 0.009f, 0.028f, 0.29f, 1.8f, true, 1),
        StarlightMoteSpec(0.46f, 0.36f, 20f, 0.013f, 0.035f, 0.38f, 3.1f, true, 2),
        StarlightMoteSpec(0.22f, 0.62f, 30f, 0.008f, 0.026f, 0.26f, 4.5f, true, 1),
        StarlightMoteSpec(0.76f, 0.58f, 22f, 0.012f, 0.030f, 0.33f, 2.3f, true, 0),
        StarlightMoteSpec(0.60f, 0.82f, 26f, 0.010f, 0.029f, 0.31f, 5.2f, true, 2),
        StarlightMoteSpec(0.08f, 0.88f, 18f, 0.014f, 0.025f, 0.41f, 0.9f, true, 0),
        StarlightMoteSpec(0.92f, 0.74f, 25f, 0.009f, 0.024f, 0.28f, 3.7f, true, 1),
        StarlightMoteSpec(0.34f, 0.12f, 19f, 0.012f, 0.031f, 0.36f, 2.7f, true, 2),
        StarlightMoteSpec(0.68f, 0.44f, 23f, 0.010f, 0.027f, 0.32f, 5.8f, true, 0),

        // Crisp starlight pinpoints (gentle foreground shimmer)
        StarlightMoteSpec(0.18f, 0.09f, 3.4f, 0.019f, 0.022f, 0.52f, 0.2f, false, 0),
        StarlightMoteSpec(0.54f, 0.15f, 2.6f, 0.022f, 0.018f, 0.58f, 1.3f, false, 2),
        StarlightMoteSpec(0.88f, 0.11f, 3.8f, 0.017f, 0.020f, 0.46f, 2.6f, false, 1),
        StarlightMoteSpec(0.31f, 0.28f, 2.8f, 0.021f, 0.024f, 0.50f, 3.9f, false, 0),
        StarlightMoteSpec(0.72f, 0.31f, 4.2f, 0.016f, 0.019f, 0.44f, 5.0f, false, 2),
        StarlightMoteSpec(0.07f, 0.43f, 3.0f, 0.020f, 0.017f, 0.55f, 0.7f, false, 1),
        StarlightMoteSpec(0.43f, 0.49f, 2.4f, 0.024f, 0.021f, 0.61f, 2.1f, false, 0),
        StarlightMoteSpec(0.91f, 0.46f, 3.5f, 0.018f, 0.018f, 0.49f, 3.4f, false, 2),
        StarlightMoteSpec(0.15f, 0.68f, 4.0f, 0.016f, 0.023f, 0.45f, 4.8f, false, 0),
        StarlightMoteSpec(0.58f, 0.64f, 2.9f, 0.021f, 0.020f, 0.54f, 5.9f, false, 1),
        StarlightMoteSpec(0.81f, 0.72f, 3.2f, 0.019f, 0.019f, 0.48f, 1.5f, false, 0),
        StarlightMoteSpec(0.27f, 0.81f, 3.6f, 0.017f, 0.022f, 0.47f, 2.9f, false, 2),
        StarlightMoteSpec(0.49f, 0.91f, 2.7f, 0.023f, 0.019f, 0.57f, 4.2f, false, 1),
        StarlightMoteSpec(0.74f, 0.89f, 4.4f, 0.015f, 0.021f, 0.43f, 5.4f, false, 0),
        StarlightMoteSpec(0.38f, 0.73f, 2.5f, 0.022f, 0.017f, 0.60f, 0.5f, false, 2),
        StarlightMoteSpec(0.64f, 0.22f, 3.1f, 0.018f, 0.020f, 0.51f, 3.2f, false, 1)
    )
}

internal fun computeStarlightMoteFrame(
    spec: StarlightMoteSpec,
    elapsedSeconds: Float,
    speedScale: Float,
    glowScale: Float,
    isMotionEnabled: Boolean
): StarlightMoteFrame {
    val safeElapsed = if (isMotionEnabled) elapsedSeconds.coerceAtLeast(0f) else 0f
    val rawY = spec.seedY - safeElapsed * spec.verticalSpeedPerSec * speedScale
    val wrappedY = ((rawY % 1f) + 1f) % 1f

    val swayOffset = if (isMotionEnabled) {
        sin((safeElapsed * spec.swayRadiansPerSec * speedScale + spec.phaseOffset).toDouble()).toFloat() * spec.swayAmplitude
    } else {
        0f
    }
    val wrappedX = (((spec.seedX + swayOffset) % 1f) + 1f) % 1f

    // Gentle edge fade near top/bottom boundaries so wrapping is completely invisible
    val edgeFade = when {
        wrappedY < 0.08f -> (wrappedY / 0.08f).coerceIn(0f, 1f)
        wrappedY > 0.92f -> ((1f - wrappedY) / 0.08f).coerceIn(0f, 1f)
        else -> 1f
    }

    val twinkle = if (isMotionEnabled) {
        (0.55 + 0.45 * sin((safeElapsed * 0.95f * speedScale + spec.phaseOffset * 1.7f).toDouble())).toFloat()
    } else {
        0.72f
    }

    val baseAlpha = if (spec.isSoftBokeh) 0.20f else 0.40f
    val maxAlpha = if (spec.isSoftBokeh) 0.28f else 0.56f
    val alpha = (baseAlpha * glowScale * twinkle * edgeFade).coerceIn(0f, maxAlpha)
    val radiusScale = 0.88f + 0.22f * twinkle

    return StarlightMoteFrame(
        normalizedX = wrappedX,
        normalizedY = wrappedY,
        alpha = alpha,
        radiusScale = radiusScale
    )
}

/**
 * Shared synchronized lighting clock holder for all calming borders, backdrops, starlight
 * motes, and touch ripples across Nepho.
 *
 * Stored as a single stable instance inside [LocalCalmLightingPhase] whose animated float
 * fields ([breath], [sweep], [drift], [elapsedSeconds]) are read strictly during Compose's
 * draw pass (`drawBehind` / `drawWithContent`), eliminating per-frame tree recomposition.
 */
@Stable
class CalmLightingPhase(
    initialBreath: Float = 0.55f,
    initialSweep: Float = 0.25f,
    initialDrift: Float = 0.35f,
    initialElapsedSeconds: Float = 0f,
    initialStyle: CalmLightingStyle = CalmLightingStyle.BREATHING_SWEEP,
    initialGlowScale: Float = 1.0f,
    initialParticleSpeedScale: Float = 1.0f,
    initialTransitionDurationMs: Int = 320,
    initialIsMotionEnabled: Boolean = true,
    initialBackdropStyle: CalmBackdropStyle = CalmBackdropStyle.SOFT_AURORA,
    initialStarlightParticlesEnabled: Boolean = true,
    initialTouchRipplesEnabled: Boolean = true
) {
    var breath by mutableFloatStateOf(initialBreath)
    var sweep by mutableFloatStateOf(initialSweep)
    var drift by mutableFloatStateOf(initialDrift)
    var elapsedSeconds by mutableFloatStateOf(initialElapsedSeconds)

    var style by mutableStateOf(initialStyle)
    var glowScale by mutableFloatStateOf(initialGlowScale)
    var particleSpeedScale by mutableFloatStateOf(initialParticleSpeedScale)
    var transitionDurationMs by mutableIntStateOf(initialTransitionDurationMs)
    var isMotionEnabled by mutableStateOf(initialIsMotionEnabled)
    var backdropStyle by mutableStateOf(initialBackdropStyle)
    var starlightParticlesEnabled by mutableStateOf(initialStarlightParticlesEnabled)
    var touchRipplesEnabled by mutableStateOf(initialTouchRipplesEnabled)

    /** Smoothed device tilt, each -1..1 (x: right tilt positive, y: top-toward-you positive). */
    var tiltX by mutableFloatStateOf(0f)
    var tiltY by mutableFloatStateOf(0f)
}

val LocalCalmLightingPhase = staticCompositionLocalOf { CalmLightingPhase() }

enum class CalmBorderIntensity {
    /** New/unread notifications, active Inbox header/bar, and Soothing Quotes card. */
    ACTIVE,
    /** Reviewed notifications, app group headers, Clock, Music, Calendar, Vault, Drawer, Minimized bars, Dock. */
    AMBIENT,
    /** Nested pills, chips, letter jumpers, and secondary compact surfaces. */
    SUBTLE
}

/** Lighting is static; the clock provider only passes content through. */
@Composable
fun ProvideCalmLightingClock(
    calmPrefs: CalmVisualPrefs = CalmVisualPrefs(),
    content: @Composable () -> Unit
) {
    content()
}

/** No ambient backdrop: the home canvas is plain black. */
fun Modifier.ambientCalmBackdrop(
    palette: NephoPalette,
    backdropOverride: CalmBackdropStyle? = null,
    starlightOverride: Boolean? = null
): Modifier = this

/** Plain white outline used by every drawer. */
fun Modifier.calmingLitBorder(
    accentColor: Color,
    cornerRadius: Dp = 16.dp,
    strokeWidth: Dp = 1.2.dp,
    intensity: CalmBorderIntensity = CalmBorderIntensity.AMBIENT,
    topEdgeOnly: Boolean = false,
    extraGlowBoost: Float = 0f
): Modifier = if (topEdgeOnly) {
    drawBehind {
        val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
        drawLine(
            color = Color.White,
            start = Offset(0f, strokePx / 2f),
            end = Offset(size.width, strokePx / 2f),
            strokeWidth = strokePx
        )
    }
} else {
    border(strokeWidth, Color.White, RoundedCornerShape(cornerRadius))
}
