package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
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

/** Touch ripples are disabled; the overlay leaves the modifier chain untouched. */
fun Modifier.calmTouchRippleOverlay(
    controller: CalmTouchRippleController,
    palette: NephoPalette,
    enabledOverride: Boolean? = null
): Modifier = this
