package com.example.ui

import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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

    /** Album art of the loaded track and how far its recessed collage has faded in (0..1). */
    var artwork by mutableStateOf<ImageBitmap?>(null)
    var artworkReveal by mutableFloatStateOf(0f)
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

/**
 * Runs a single lifecycle-aware monotonic frame clock scaled by [CalmVisualPrefs.animationPace]
 * so every border, ambient backdrop, starlight mote, and touch ripple moves in smooth visual
 * harmony on real Android devices—even when Android's global animator scale or battery saver
 * dampens standard Compose infinite transitions—while automatically pausing in the background
 * and when the user chooses Nepho's [CalmAnimationPace.STILL] mode.
 */
@Composable
fun ProvideCalmLightingClock(
    calmPrefs: CalmVisualPrefs = CalmVisualPrefs(),
    content: @Composable () -> Unit
) {
    val timing = CalmLightingTiming.from(calmPrefs)
    val lifecycleOwner = LocalLifecycleOwner.current
    val clockState = remember { CalmLightingPhase() }

    SideEffect {
        clockState.style = calmPrefs.lightingStyle
        clockState.glowScale = timing.glowScale
        clockState.particleSpeedScale = timing.particleSpeedScale
        clockState.transitionDurationMs = timing.transitionDurationMs
        clockState.isMotionEnabled = timing.isMotionEnabled
        clockState.backdropStyle = calmPrefs.backdropStyle
        clockState.starlightParticlesEnabled = calmPrefs.starlightParticlesEnabled
        clockState.touchRipplesEnabled = calmPrefs.touchRipplesEnabled
    }

    LaunchedEffect(lifecycleOwner, timing) {
        if (!timing.isMotionEnabled) {
            clockState.breath = 0.55f
            clockState.sweep = 0.25f
            clockState.drift = 0.35f
            return@LaunchedEffect
        }

        // Preserve continuity across pace changes and screen resumes using real wall-clock nanos
        var accumulatedNanos = (clockState.elapsedSeconds * 1_000_000_000f).toLong().coerceAtLeast(0L)

        suspend fun runFrameLoop() {
            var lastWallNanos = System.nanoTime()
            while (true) {
                withFrameNanos {
                    val nowWallNanos = System.nanoTime()
                    // Clamp delta to 100ms so waking from sleep glides smoothly without visual jumps
                    val deltaNanos = (nowWallNanos - lastWallNanos).coerceIn(0L, 100_000_000L)
                    lastWallNanos = nowWallNanos
                    accumulatedNanos += deltaNanos

                    val elapsedMs = accumulatedNanos / 1_000_000L
                    val phases = computeCalmWavePhases(elapsedMs, timing)
                    clockState.breath = phases.breath
                    clockState.sweep = phases.sweep
                    clockState.drift = phases.drift
                    clockState.elapsedSeconds = accumulatedNanos / 1_000_000_000f
                }
            }
        }

        // Pause automatically when backgrounded / screen off to protect battery.
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            runFrameLoop()
        }
    }

    CompositionLocalProvider(
        LocalCalmLightingPhase provides clockState,
        content = content
    )
}

/**
 * Renders a serene, low-stimulation atmospheric backdrop AND optional drifting starlight bokeh
 * particles behind the home canvas (or settings preview card) synchronized to [LocalCalmLightingPhase].
 */
fun Modifier.ambientCalmBackdrop(
    palette: NephoPalette,
    backdropOverride: CalmBackdropStyle? = null,
    starlightOverride: Boolean? = null
): Modifier = composed {
    val phase = LocalCalmLightingPhase.current

    drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val activeStyle = backdropOverride ?: phase.backdropStyle
        val showStarlight = starlightOverride ?: phase.starlightParticlesEnabled
        val breath = phase.breath.coerceIn(0f, 1f)
        val drift = phase.drift.coerceIn(0f, 1f)
        val scale = phase.glowScale

        phase.artwork?.let { art ->
            if (phase.artworkReveal > 0.005f) {
                drawAlbumArtCollage(art, phase.artworkReveal, phase.drift, palette)
            }
        }

        when (activeStyle) {
            CalmBackdropStyle.OFF -> Unit
            CalmBackdropStyle.SOFT_AURORA -> {
                val primaryCenter = Offset(
                    x = size.width * (0.18f + 0.28f * drift),
                    y = size.height * (0.14f + 0.10f * breath)
                )
                val secondaryCenter = Offset(
                    x = size.width * (0.84f - 0.26f * drift),
                    y = size.height * (0.76f - 0.12f * breath)
                )
                val primaryRadius = (maxOf(size.width, size.height) * 0.72f).coerceAtLeast(1f)
                val secondaryRadius = (maxOf(size.width, size.height) * 0.66f).coerceAtLeast(1f)

                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.calmBlue.copy(alpha = (0.16f * scale * (0.70f + 0.30f * breath)).coerceIn(0f, 0.32f)),
                            palette.calmBlueDeep.copy(alpha = (0.07f * scale).coerceIn(0f, 0.16f)),
                            Color.Transparent
                        ),
                        center = primaryCenter,
                        radius = primaryRadius
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.calmBlueBright.copy(alpha = (0.07f * scale * (0.6f + 0.4f * drift)).coerceIn(0f, 0.16f)),
                            Color.Transparent
                        ),
                        center = Offset(size.width * (0.5f + 0.2f * (breath - 0.5f)), size.height * (0.46f + 0.1f * drift)),
                        radius = maxOf(size.width, size.height) * 0.5f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.secondaryAccent.copy(alpha = (0.13f * scale * (0.68f + 0.32f * (1f - breath))).coerceIn(0f, 0.26f)),
                            palette.accent.copy(alpha = (0.045f * scale).coerceIn(0f, 0.10f)),
                            Color.Transparent
                        ),
                        center = secondaryCenter,
                        radius = secondaryRadius
                    )
                )
            }

            CalmBackdropStyle.MIDNIGHT_HORIZON -> {
                val topAlpha = (0.17f * scale * (0.68f + 0.32f * breath)).coerceIn(0f, 0.32f)
                val bottomAlpha = (0.15f * scale * (0.64f + 0.36f * drift)).coerceIn(0f, 0.28f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to palette.calmBlue.copy(alpha = topAlpha),
                            0.32f to Color.Transparent,
                            0.70f to Color.Transparent,
                            1.0f to palette.accent.copy(alpha = bottomAlpha)
                        )
                    )
                )
            }

            CalmBackdropStyle.BREATHING_MIST -> {
                val center = Offset(size.width * 0.5f, size.height * (0.42f + 0.05f * drift))
                val radius = (minOf(size.width, size.height) * (0.58f + 0.22f * breath)).coerceAtLeast(1f)
                val peakAlpha = (0.16f * scale * (0.58f + 0.42f * breath)).coerceIn(0f, 0.32f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.calmBlueBright.copy(alpha = peakAlpha),
                            palette.accent.copy(alpha = peakAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = radius
                    )
                )
            }
        }

        if (activeStyle != CalmBackdropStyle.OFF) {
            // Soft vignette adds depth by darkening the edges
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = maxOf(size.width, size.height) * 0.78f
                )
            )
        }

        if (showStarlight) {
            drawStarlightBokehField(
                phase = phase,
                palette = palette
            )
        }
    }
}

private val agedArtFilter: ColorFilter by lazy {
    // Desaturate, then warm-shift toward faded sepia
    val matrix = ColorMatrix().apply { setToSaturation(0.38f) }
    matrix *= ColorMatrix(
        floatArrayOf(
            1.10f, 0f, 0f, 0f, 14f,
            0f, 0.98f, 0f, 0f, 8f,
            0f, 0f, 0.80f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    ColorFilter.colorMatrix(matrix)
}

/** One recessed fragment of the collage: source crop (fractions), placement, depth and drift. */
private class ArtPiece(
    val srcX: Float, val srcY: Float, val srcSize: Float,
    val cx: Float, val cy: Float, val widthFrac: Float, val aspect: Float,
    val rotation: Float, val alpha: Float, val driftScale: Float
)

private val artPieces = listOf(
    ArtPiece(0.50f, 0.18f, 0.30f, 0.24f, 0.22f, 0.62f, 1.25f, -6f, 0.15f, 0.8f),
    ArtPiece(0.18f, 0.55f, 0.32f, 0.80f, 0.42f, 0.55f, 1.0f, 5f, 0.13f, 1.2f),
    ArtPiece(0.62f, 0.62f, 0.26f, 0.30f, 0.74f, 0.50f, 0.85f, 3f, 0.16f, 1.6f),
    ArtPiece(0.30f, 0.30f, 0.22f, 0.78f, 0.86f, 0.38f, 1.1f, -4f, 0.12f, 2.0f)
)

/**
 * Deep-background collage built from the album art: one huge zoomed, faded close-up filling
 * the page, plus smaller crops at different depths. Everything is desaturated and warmed so it
 * reads as aged, recessed paper; feathered edges, grain and a dark veil push it far back.
 */
private fun DrawScope.drawAlbumArtCollage(
    art: ImageBitmap,
    reveal: Float,
    drift: Float,
    palette: NephoPalette
) {
    val w = size.width
    val h = size.height
    val aw = art.width
    val ah = art.height
    if (aw <= 0 || ah <= 0) return
    val r = reveal.coerceIn(0f, 1f)
    val d = drift - 0.5f

    // Deepest layer: heavily zoomed centre crop covering the whole page
    val zoom = 0.34f
    val cropW = (aw * zoom).toInt().coerceAtLeast(1)
    val cropH = (cropW * h / w).toInt().coerceIn(1, ah)
    val srcX = ((aw - cropW) * (0.5f + 0.25f * d)).toInt().coerceIn(0, (aw - cropW).coerceAtLeast(0))
    val srcY = ((ah - cropH) * (0.45f - 0.2f * d)).toInt().coerceIn(0, (ah - cropH).coerceAtLeast(0))
    drawImage(
        image = art,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(cropW.coerceAtMost(aw), cropH),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(w.toInt(), h.toInt()),
        alpha = 0.26f * r,
        colorFilter = agedArtFilter,
        filterQuality = FilterQuality.Low
    )

    // Mid-depth collage fragments, each drifting at its own pace for parallax
    for (piece in artPieces) {
        val pw = w * piece.widthFrac
        val ph = pw * piece.aspect
        val cx = w * piece.cx + d * w * 0.05f * piece.driftScale
        val cy = h * piece.cy - d * h * 0.03f * piece.driftScale
        val side = (minOf(aw, ah) * piece.srcSize).toInt().coerceAtLeast(1)
        val sx = ((aw - side) * piece.srcX).toInt().coerceIn(0, (aw - side).coerceAtLeast(0))
        val sy = ((ah - side) * piece.srcY).toInt().coerceIn(0, (ah - side).coerceAtLeast(0))
        rotate(piece.rotation, Offset(cx, cy)) {
            val left = cx - pw / 2f
            val top = cy - ph / 2f
            drawImage(
                image = art,
                srcOffset = IntOffset(sx, sy),
                srcSize = IntSize(side, side),
                dstOffset = IntOffset(left.toInt(), top.toInt()),
                dstSize = IntSize(pw.toInt().coerceAtLeast(1), ph.toInt().coerceAtLeast(1)),
                alpha = piece.alpha * r,
                colorFilter = agedArtFilter,
                filterQuality = FilterQuality.Low
            )
            // Feather the fragment edges into the background
            val feather = pw * 0.22f
            val bg = palette.background
            drawRect(Brush.horizontalGradient(listOf(bg, Color.Transparent), startX = left, endX = left + feather),
                Offset(left, top), Size(feather, ph))
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, bg), startX = left + pw - feather, endX = left + pw),
                Offset(left + pw - feather, top), Size(feather, ph))
            drawRect(Brush.verticalGradient(listOf(bg, Color.Transparent), startY = top, endY = top + feather),
                Offset(left, top), Size(pw, feather))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, bg), startY = top + ph - feather, endY = top + ph),
                Offset(left, top + ph - feather), Size(pw, feather))
        }
    }

    // Aged-paper tint and a deep veil so the art sits far behind the content
    drawRect(Color(0xFF8A6A48).copy(alpha = 0.07f * r))
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, palette.background.copy(alpha = 0.55f * r)),
            center = Offset(w / 2f, h / 2f),
            radius = maxOf(w, h) * 0.7f
        )
    )

    // Film grain and dust specks
    var seed = 0x5DEECE66DL
    fun next(): Float {
        seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
        return (seed % 10_000L) / 10_000f
    }
    repeat(90) {
        val dark = it % 3 != 0
        drawCircle(
            color = (if (dark) Color.Black else Color(0xFFF3E6CF)).copy(alpha = (0.05f + 0.05f * next()) * r),
            radius = 0.5.dp.toPx() + next() * 1.1.dp.toPx(),
            center = Offset(next() * w, next() * h)
        )
    }
}

private fun DrawScope.drawStarlightBokehField(
    phase: CalmLightingPhase,
    palette: NephoPalette
) {
    val elapsed = phase.elapsedSeconds
    val speedScale = phase.particleSpeedScale
    val glowScale = phase.glowScale
    val motionEnabled = phase.isMotionEnabled
    val isCompactPreview = size.height < 180.dp.toPx()
    val sizeScale = if (isCompactPreview) 0.62f else 1f
    val softMistWhite = lerp(palette.calmBlueBright, Color.White, 0.48f)
    val indigoMist = lerp(palette.secondaryAccent, palette.calmBlueBright, 0.35f)
    val warmGlow = lerp(Color(0xFFFFE2B8), palette.accent, 0.25f)
    val roseMist = lerp(Color(0xFFD9B8FF), palette.secondaryAccent, 0.3f)

    val motes = StarlightField.motes
    val step = if (isCompactPreview) 2 else 1
    var index = 0
    while (index < motes.size) {
        val spec = motes[index]
        val frame = computeStarlightMoteFrame(
            spec = spec,
            elapsedSeconds = elapsed,
            speedScale = speedScale,
            glowScale = glowScale,
            isMotionEnabled = motionEnabled
        )
        if (frame.alpha > 0.01f) {
            val baseColor = when (spec.colorVariant) {
                0 -> palette.calmBlueBright
                1 -> indigoMist
                2 -> softMistWhite
                3 -> warmGlow
                else -> roseMist
            }
            val cx = frame.normalizedX * size.width
            val cy = frame.normalizedY * size.height
            val radiusPx = (spec.radiusDp.dp.toPx() * frame.radiusScale * sizeScale).coerceAtLeast(1.2f)
            val center = Offset(cx, cy)

            if (spec.isSoftBokeh) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            baseColor.copy(alpha = frame.alpha),
                            baseColor.copy(alpha = frame.alpha * 0.35f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = radiusPx
                    ),
                    radius = radiusPx,
                    center = center
                )
                if (radiusPx > 14.dp.toPx() * sizeScale) {
                    drawCircle(
                        color = baseColor.copy(alpha = frame.alpha * 0.55f),
                        radius = radiusPx * 0.8f,
                        center = center,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }
            } else {
                // Soft outer starlight halo + luminous pinpoint core
                val haloRadius = radiusPx * 2.5f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            baseColor.copy(alpha = frame.alpha * 0.65f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = center
                )
                drawCircle(
                    color = softMistWhite.copy(alpha = (frame.alpha * 1.15f).coerceIn(0f, 0.72f)),
                    radius = radiusPx * 0.52f,
                    center = center
                )
                if (spec.radiusDp > 3.2f) {
                    val arm = radiusPx * 2.6f
                    val sparkle = softMistWhite.copy(alpha = frame.alpha * 0.5f)
                    drawLine(sparkle, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 0.8.dp.toPx())
                    drawLine(sparkle, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 0.8.dp.toPx())
                }
            }
        }
        index += step
    }
}

/**
 * Draws the user's selected calming lighting effect along a rounded border
 * (or top edge when [topEdgeOnly] is true, e.g., for the bottom shortcut dock).
 * [extraGlowBoost] (0f..1f) smoothly intensifies luminance during tactile interactions
 * such as dragging upward on the bottom bar.
 */
fun Modifier.calmingLitBorder(
    accentColor: Color,
    cornerRadius: Dp = 16.dp,
    strokeWidth: Dp = 1.2.dp,
    intensity: CalmBorderIntensity = CalmBorderIntensity.AMBIENT,
    topEdgeOnly: Boolean = false,
    extraGlowBoost: Float = 0f
): Modifier = composed {
    val phase = LocalCalmLightingPhase.current
    val palette = LocalNephoPalette.current
    val highlightColor = lerp(accentColor, Color.White, 0.48f)
    val auroraCompanion = lerp(palette.calmBlueBright, palette.secondaryAccent, 0.45f)

    val (baseMinAlpha, baseMaxAlpha, sweepPeakAlpha, glowAlpha, glowSpreadMultiplier) = when (intensity) {
        CalmBorderIntensity.ACTIVE -> BorderIntensitySpec(
            baseMinAlpha = 0.40f,
            baseMaxAlpha = 0.76f,
            sweepPeakAlpha = 0.96f,
            glowAlpha = 0.27f,
            glowSpreadMultiplier = 2.7f
        )
        CalmBorderIntensity.AMBIENT -> BorderIntensitySpec(
            baseMinAlpha = 0.26f,
            baseMaxAlpha = 0.54f,
            sweepPeakAlpha = 0.78f,
            glowAlpha = 0.16f,
            glowSpreadMultiplier = 2.2f
        )
        CalmBorderIntensity.SUBTLE -> BorderIntensitySpec(
            baseMinAlpha = 0.18f,
            baseMaxAlpha = 0.38f,
            sweepPeakAlpha = 0.54f,
            glowAlpha = 0.10f,
            glowSpreadMultiplier = 1.7f
        )
    }

    drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent

        val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
        val boost = extraGlowBoost.coerceIn(0f, 1f)
        val style = phase.style

        if (style == CalmLightingStyle.OFF && boost <= 0.01f) {
            val hairlineAlpha = when (intensity) {
                CalmBorderIntensity.ACTIVE -> 0.40f
                CalmBorderIntensity.AMBIENT -> 0.22f
                CalmBorderIntensity.SUBTLE -> 0.16f
            }
            if (topEdgeOnly) {
                val y = strokePx / 2f
                drawLine(
                    color = accentColor.copy(alpha = hairlineAlpha),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = strokePx
                )
            } else {
                val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
                val halfStroke = strokePx / 2f
                drawRoundRect(
                    color = accentColor.copy(alpha = hairlineAlpha),
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(
                        width = (size.width - strokePx).coerceAtLeast(1f),
                        height = (size.height - strokePx).coerceAtLeast(1f)
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = strokePx)
                )
            }
            return@drawWithContent
        }

        val effectiveBreath = if (style == CalmLightingStyle.STILL_MIST) 0.62f else phase.breath.coerceIn(0f, 1f)
        val sweep = phase.sweep.coerceIn(0f, 1f)
        val drift = phase.drift.coerceIn(0f, 1f)
        val scale = (phase.glowScale + boost * 0.65f).coerceIn(0.4f, 1.95f)

        val baseAlpha = ((baseMinAlpha + (baseMaxAlpha - baseMinAlpha) * effectiveBreath) * scale).coerceIn(0.08f, 0.96f)
        val peakAlpha = (sweepPeakAlpha * scale).coerceIn(0.16f, 1.0f)
        val scaledGlowAlpha = (glowAlpha * scale * (0.52f + 0.48f * effectiveBreath)).coerceIn(0.03f, 0.46f)

        if (topEdgeOnly) {
            val y = strokePx / 2f
            val wavePos = when (style) {
                CalmLightingStyle.TIDE_WAVE -> 0.5f + 0.42f * sin(sweep * 2.0 * PI).toFloat()
                CalmLightingStyle.STILL_MIST -> 0.5f
                else -> -0.25f + sweep * 1.5f
            }
            val centerX = wavePos * size.width
            val halfSpan = size.width * if (style == CalmLightingStyle.MOONLIGHT_HALO) 0.52f else 0.36f
            val midAccent = if (style == CalmLightingStyle.AURORA_SHIMMER) auroraCompanion else accentColor
            val brush = if (style == CalmLightingStyle.STILL_MIST) {
                Brush.horizontalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = baseAlpha * 0.72f),
                        highlightColor.copy(alpha = baseAlpha),
                        accentColor.copy(alpha = baseAlpha * 0.72f)
                    )
                )
            } else {
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to accentColor.copy(alpha = baseAlpha),
                        0.32f to midAccent.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(1f)),
                        0.50f to highlightColor.copy(alpha = peakAlpha),
                        0.68f to midAccent.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(1f)),
                        1.0f to accentColor.copy(alpha = baseAlpha)
                    ),
                    startX = centerX - halfSpan,
                    endX = centerX + halfSpan
                )
            }
            drawLine(
                color = midAccent.copy(alpha = scaledGlowAlpha),
                start = Offset(0f, y + strokePx * 0.5f),
                end = Offset(size.width, y + strokePx * 0.5f),
                strokeWidth = strokePx * glowSpreadMultiplier
            )
            drawLine(
                brush = brush,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = strokePx * (1f + boost * 0.35f)
            )
            return@drawWithContent
        }

        val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
        val halfStroke = strokePx / 2f
        val rectTopLeft = Offset(halfStroke, halfStroke)
        val rectSize = Size(
            width = (size.width - strokePx).coerceAtLeast(1f),
            height = (size.height - strokePx).coerceAtLeast(1f)
        )
        val cr = CornerRadius(radiusPx, radiusPx)
        val bloomStrokePx = strokePx * glowSpreadMultiplier

        when (style) {
            CalmLightingStyle.STILL_MIST -> {
                drawRoundRect(
                    color = accentColor.copy(alpha = scaledGlowAlpha * 0.85f),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = bloomStrokePx)
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            highlightColor.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(0.92f)),
                            accentColor.copy(alpha = baseAlpha)
                        )
                    ),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = strokePx)
                )
            }

            CalmLightingStyle.MOONLIGHT_HALO -> {
                val angle = sweep * 2.0 * PI
                val haloCenter = Offset(
                    x = size.width * (0.5f + 0.44f * cos(angle).toFloat()),
                    y = size.height * (0.5f + 0.44f * sin(angle).toFloat())
                )
                val haloRadius = (maxOf(size.width, size.height) * 0.72f).coerceAtLeast(1f)
                drawRoundRect(
                    color = accentColor.copy(alpha = scaledGlowAlpha * 0.85f),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = bloomStrokePx)
                )
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            highlightColor.copy(alpha = peakAlpha * (0.76f + 0.24f * effectiveBreath)),
                            accentColor.copy(alpha = (baseAlpha + 0.10f).coerceAtMost(1f)),
                            accentColor.copy(alpha = baseAlpha * 0.65f)
                        ),
                        center = haloCenter,
                        radius = haloRadius
                    ),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = strokePx)
                )
            }

            CalmLightingStyle.TIDE_WAVE -> {
                val tideCenterX = size.width * (0.5f + 0.45f * sin(sweep * 2.0 * PI).toFloat())
                val tideSpan = size.width * 0.48f
                drawRoundRect(
                    color = accentColor.copy(alpha = scaledGlowAlpha),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = bloomStrokePx)
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to accentColor.copy(alpha = baseAlpha * 0.85f),
                            0.35f to accentColor.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(1f)),
                            0.50f to highlightColor.copy(alpha = peakAlpha),
                            0.65f to accentColor.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(1f)),
                            1.0f to accentColor.copy(alpha = baseAlpha * 0.85f)
                        ),
                        startX = tideCenterX - tideSpan,
                        endX = tideCenterX + tideSpan
                    ),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = strokePx)
                )
            }

            CalmLightingStyle.AURORA_SHIMMER -> {
                val angleRad = sweep * 2.0 * PI
                val dx = cos(angleRad).toFloat()
                val dy = sin(angleRad).toFloat()
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val rx = size.width * 0.68f
                val ry = size.height * 0.68f
                val shiftedTint = lerp(accentColor, auroraCompanion, 0.35f + 0.45f * drift)

                drawRoundRect(
                    color = shiftedTint.copy(alpha = scaledGlowAlpha),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = bloomStrokePx)
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to accentColor.copy(alpha = baseAlpha),
                            0.28f to auroraCompanion.copy(alpha = (baseAlpha + 0.16f).coerceAtMost(1f)),
                            0.50f to highlightColor.copy(alpha = peakAlpha * (0.78f + 0.22f * effectiveBreath)),
                            0.74f to shiftedTint.copy(alpha = (baseAlpha + 0.14f).coerceAtMost(1f)),
                            1.0f to accentColor.copy(alpha = baseAlpha)
                        ),
                        start = Offset(cx - dx * rx, cy - dy * ry),
                        end = Offset(cx + dx * rx, cy + dy * ry)
                    ),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = strokePx)
                )
            }

            CalmLightingStyle.BREATHING_SWEEP,
            CalmLightingStyle.OFF -> {
                drawRoundRect(
                    color = accentColor.copy(alpha = scaledGlowAlpha),
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = bloomStrokePx)
                )

                val angleRad = sweep * 2.0 * PI
                val dx = cos(angleRad).toFloat()
                val dy = sin(angleRad).toFloat()
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val rx = size.width * 0.65f
                val ry = size.height * 0.65f
                val start = Offset(cx - dx * rx, cy - dy * ry)
                val end = Offset(cx + dx * rx, cy + dy * ry)

                val sweepBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to accentColor.copy(alpha = baseAlpha),
                        0.34f to accentColor.copy(alpha = (baseAlpha + 0.08f).coerceAtMost(1f)),
                        0.52f to highlightColor.copy(alpha = peakAlpha * (0.78f + 0.22f * effectiveBreath)),
                        0.70f to accentColor.copy(alpha = (baseAlpha + 0.08f).coerceAtMost(1f)),
                        1.0f to accentColor.copy(alpha = baseAlpha)
                    ),
                    start = start,
                    end = end
                )

                drawRoundRect(
                    brush = sweepBrush,
                    topLeft = rectTopLeft,
                    size = rectSize,
                    cornerRadius = cr,
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

private data class BorderIntensitySpec(
    val baseMinAlpha: Float,
    val baseMaxAlpha: Float,
    val sweepPeakAlpha: Float,
    val glowAlpha: Float,
    val glowSpreadMultiplier: Float
)
