package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NephoPalette
import kotlin.math.pow

/**
 * Immutable record of a single gentle touch halo or top-down pull-to-check lunar wave.
 */
@Immutable
internal data class CalmTouchRipple(
    val id: Long,
    val originX: Float,
    val originY: Float,
    val startElapsedSeconds: Float,
    val durationSeconds: Float,
    val isPullWave: Boolean = false
)

/**
 * Pure lifecycle progress helper (`0f..1f`; values >= 1f mean the ripple has finished).
 */
internal fun computeRippleProgress(
    ripple: CalmTouchRipple,
    currentElapsedSeconds: Float
): Float {
    if (ripple.durationSeconds <= 0f) return 1f
    val delta = (currentElapsedSeconds - ripple.startElapsedSeconds).coerceAtLeast(0f)
    return (delta / ripple.durationSeconds).coerceIn(0f, 1f)
}

/**
 * Cubic ease-out curve for calm deceleration as halos expand outward.
 */
internal fun easeOutCalmCubic(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    return 1f - (1f - clamped).pow(3)
}

/**
 * Lightweight, zero-allocation-friendly controller tracking up to [MAX_ACTIVE_RIPPLES]
 * concurrent touch halos and pull-to-check lunar waves.
 */
@Stable
class CalmTouchRippleController {
    internal val ripples = mutableStateListOf<CalmTouchRipple>()
    private var nextId = 1L

    fun emitTouchRipple(origin: Offset, nowSeconds: Float) {
        pruneExpired(nowSeconds)
        while (ripples.size >= MAX_ACTIVE_RIPPLES) {
            ripples.removeAt(0)
        }
        ripples.add(
            CalmTouchRipple(
                id = nextId++,
                originX = origin.x,
                originY = origin.y,
                startElapsedSeconds = nowSeconds,
                durationSeconds = TOUCH_RIPPLE_DURATION_SECONDS,
                isPullWave = false
            )
        )
    }

    fun triggerPullWave(nowSeconds: Float) {
        pruneExpired(nowSeconds)
        // Replace any stale pull wave so repeated pulls stay clean and graceful
        ripples.removeAll { it.isPullWave }
        while (ripples.size >= MAX_ACTIVE_RIPPLES) {
            ripples.removeAt(0)
        }
        ripples.add(
            CalmTouchRipple(
                id = nextId++,
                originX = 0f,
                originY = 0f,
                startElapsedSeconds = nowSeconds,
                durationSeconds = PULL_WAVE_DURATION_SECONDS,
                isPullWave = true
            )
        )
    }

    fun pruneExpired(nowSeconds: Float) {
        var index = ripples.lastIndex
        while (index >= 0) {
            if (computeRippleProgress(ripples[index], nowSeconds) >= 1f) {
                ripples.removeAt(index)
            }
            index--
        }
    }

    fun clear() {
        ripples.clear()
    }

    companion object {
        internal const val MAX_ACTIVE_RIPPLES = 6
        internal const val TOUCH_RIPPLE_DURATION_SECONDS = 1.08f
        internal const val PULL_WAVE_DURATION_SECONDS = 1.35f
    }
}

@Composable
fun rememberCalmTouchRippleController(): CalmTouchRippleController =
    remember { CalmTouchRippleController() }

/**
 * Passively observes pointer downs on [PointerEventPass.Initial] without consuming events
 * (so scrolling, tapping cards, swiping, pull-to-refresh, and double-tap screen-off remain
 * 100% untouched) and draws gentle expanding watercolor halos plus top-edge pull-to-check
 * lunar mist waves directly in the Compose draw pass.
 */
fun Modifier.calmTouchRippleOverlay(
    controller: CalmTouchRippleController,
    palette: NephoPalette,
    enabledOverride: Boolean? = null
): Modifier = composed {
    val phase = LocalCalmLightingPhase.current
    val enabled = (enabledOverride ?: phase.touchRipplesEnabled) && phase.isMotionEnabled
    val currentEnabled = rememberUpdatedState(enabled)

    androidx.compose.runtime.LaunchedEffect(controller.ripples.size, enabled) {
        if (!enabled) {
            controller.clear()
            return@LaunchedEffect
        }
        if (controller.ripples.isNotEmpty()) {
            kotlinx.coroutines.delay(1_450L)
            controller.pruneExpired(phase.elapsedSeconds)
        }
    }

    this
        .pointerInput(controller, phase) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!currentEnabled.value) continue
                    for (change in event.changes) {
                        if (change.pressed && !change.previousPressed) {
                            controller.emitTouchRipple(
                                origin = change.position,
                                nowSeconds = phase.elapsedSeconds
                            )
                        }
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            if (!enabled) return@drawWithContent
            if (size.width <= 0f || size.height <= 0f) return@drawWithContent

            val activeRipples = controller.ripples
            if (activeRipples.isEmpty()) return@drawWithContent

            val now = phase.elapsedSeconds
            val scale = phase.glowScale.coerceIn(0.5f, 1.6f)
            val maxTouchRadiusPx = 128.dp.toPx()
            val primaryRingWidthPx = 1.8.dp.toPx()
            val innerRingWidthPx = 1.1.dp.toPx()
            val glowColor = lerp(palette.calmBlueBright, Color.White, 0.28f)
            val outerMistColor = lerp(palette.calmBlue, palette.secondaryAccent, 0.35f)

            for (i in 0 until activeRipples.size) {
                val ripple = activeRipples[i]
                val progress = computeRippleProgress(ripple, now)
                if (progress >= 1f) continue

                val eased = easeOutCalmCubic(progress)
                val fadeOut = (1f - progress).pow(1.45f)

                if (ripple.isPullWave) {
                    // Serene top-down lunar mist wave gliding softly across the inbox
                    val waveY = size.height * (0.04f + 0.56f * eased)
                    val bandHalfHeight = (size.height * 0.16f).coerceIn(56.dp.toPx(), 150.dp.toPx())
                    val crestAlpha = (0.26f * scale * fadeOut).coerceIn(0f, 0.42f)
                    val bodyAlpha = (0.13f * scale * fadeOut).coerceIn(0f, 0.24f)

                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.42f to outerMistColor.copy(alpha = bodyAlpha),
                                0.56f to glowColor.copy(alpha = crestAlpha),
                                0.72f to outerMistColor.copy(alpha = bodyAlpha * 0.65f),
                                1.0f to Color.Transparent
                            ),
                            startY = waveY - bandHalfHeight,
                            endY = waveY + bandHalfHeight
                        )
                    )

                    val haloCenter = Offset(size.width * 0.5f, waveY)
                    val haloRadius = (size.width * (0.45f + 0.30f * eased)).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = (0.20f * scale * fadeOut).coerceIn(0f, 0.34f)),
                                palette.calmBlue.copy(alpha = (0.08f * scale * fadeOut).coerceIn(0f, 0.16f)),
                                Color.Transparent
                            ),
                            center = haloCenter,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = haloCenter
                    )
                } else {
                    val center = Offset(ripple.originX, ripple.originY)
                    val outerRadius = (16.dp.toPx() + maxTouchRadiusPx * eased).coerceAtLeast(1f)
                    val innerRadius = (outerRadius * 0.62f).coerceAtLeast(1f)

                    // Soft watercolor radial glow under the finger
                    val bloomAlpha = (0.20f * scale * fadeOut).coerceIn(0f, 0.34f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = bloomAlpha),
                                outerMistColor.copy(alpha = bloomAlpha * 0.45f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = outerRadius
                        ),
                        radius = outerRadius,
                        center = center
                    )

                    // Primary crisp translucent light ring
                    drawCircle(
                        color = glowColor.copy(alpha = (0.42f * scale * fadeOut).coerceIn(0f, 0.62f)),
                        radius = outerRadius * 0.88f,
                        center = center,
                        style = Stroke(width = primaryRingWidthPx)
                    )

                    // Delicate secondary trailing ring
                    if (progress > 0.08f) {
                        drawCircle(
                            color = outerMistColor.copy(alpha = (0.26f * scale * fadeOut).coerceIn(0f, 0.42f)),
                            radius = innerRadius,
                            center = center,
                            style = Stroke(width = innerRingWidthPx)
                        )
                    }
                }
            }
        }
}
