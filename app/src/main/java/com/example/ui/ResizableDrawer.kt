package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private const val MIN_RESET_DP = 80f
private const val MAX_DRAWER_DP = 900f

/**
 * Lets the user long-press a drawer and drag vertically to resize it. The drawer grows to the
 * chosen height (it never shrinks below its content), and [content] receives the effective
 * height in dp, or null for automatic sizing, so it can scale and re-arrange itself.
 * Dragging back down to the natural size restores automatic sizing.
 */
@Composable
fun ResizableDrawer(
    heightDp: Float?,
    onHeightChange: (Float?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable (effectiveHeightDp: Float?) -> Unit
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val touchSlop = LocalViewConfiguration.current.touchSlop
    var liveHeightDp by remember { mutableFloatStateOf(-1f) }
    var measuredPx by remember { mutableIntStateOf(0) }
    var naturalPx by remember { mutableIntStateOf(0) }
    val resizing = liveHeightDp >= 0f
    val effective = if (!enabled) null else if (resizing) liveHeightDp else heightDp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged {
                measuredPx = it.height
                if (effective == null) naturalPx = it.height
            }
            .layout { measurable, constraints ->
                val minPx = effective?.let { (it * density.density).roundToInt() } ?: 0
                val bounded = if (constraints.hasBoundedHeight) minPx.coerceAtMost(constraints.maxHeight) else minPx
                val placeable = measurable.measure(
                    Constraints(
                        minWidth = constraints.minWidth,
                        maxWidth = constraints.maxWidth,
                        minHeight = bounded.coerceAtLeast(constraints.minHeight),
                        maxHeight = constraints.maxHeight
                    )
                )
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }
            .alpha(if (resizing) 0.92f else 1f)
            .pointerInput(enabled, longPressMs, touchSlop) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val released = withTimeoutOrNull(longPressMs) {
                        var done = false
                        while (!done) {
                            val change = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.id == down.id }
                            done = change == null || !change.pressed ||
                                (change.position - down.position).getDistance() > touchSlop
                        }
                        true
                    }
                    if (released != null) return@awaitEachGesture

                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    var heightPx = measuredPx.toFloat()
                    liveHeightDp = heightPx / density.density
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        heightPx = (heightPx + change.positionChange().y)
                            .coerceIn(0f, MAX_DRAWER_DP * density.density)
                        liveHeightDp = heightPx / density.density
                        change.consume()
                    }
                    val finalDp = liveHeightDp
                    liveHeightDp = -1f
                    val resetDp = maxOf(MIN_RESET_DP, naturalPx / density.density)
                    onHeightChange(if (finalDp <= resetDp) null else finalDp)
                }
            }
    ) {
        content(effective)
    }
}
