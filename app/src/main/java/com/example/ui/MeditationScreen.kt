package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.AmbientSoundSettings
import kotlin.math.pow
import kotlin.math.sin

/** A single expanding water ripple spawned by a touch or drag on the meditation pond. */
@Immutable
private data class WaterWave(
    val x: Float,
    val y: Float,
    val startSeconds: Float,
    val strength: Float
)

private const val WAVE_LIFETIME_SECONDS = 3.2f
private const val MAX_WAVES = 14

/**
 * Immersive full-screen meditation session: a deep ambient pad-and-noise bed (played
 * by the ambient sound service so it survives the screen turning off) grounds the
 * space, touches and slow finger drifts voice deep ambient pads (pitch from position,
 * swell from speed), and every interaction sends soft water waves rippling across
 * the surface.
 */
@Composable
fun MeditationScreen(
    soundSettings: AmbientSoundSettings,
    onOpenSoundMenu: () -> Unit,
    onClose: () -> Unit,
    onPadTouch: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val currentMuted = rememberUpdatedState(soundSettings.muted)
    val currentPadTouch = rememberUpdatedState(onPadTouch)

    var nowSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                nowSeconds = (frame - startNanos) / 1_000_000_000f
            }
        }
    }

    val stars = remember { makeStars(48) }
    val fireflies = remember { makeFireflies(14) }
    val auroraColors = remember {
        listOf(Color(0xFF3FB8A5), Color(0xFF5B7FD6), Color(0xFF8E6FD0))
    }
    val breath by remember { derivedStateOf { breathStateAt(nowSeconds) } }

    val waves = remember { mutableStateListOf<WaterWave>() }
    val spawnWave: (Offset, Float) -> Unit = { position, strength ->
        var index = waves.lastIndex
        while (index >= 0) {
            if (nowSeconds - waves[index].startSeconds >= WAVE_LIFETIME_SECONDS) {
                waves.removeAt(index)
            }
            index--
        }
        while (waves.size >= MAX_WAVES) {
            waves.removeAt(0)
        }
        waves.add(
            WaterWave(
                x = position.x,
                y = position.y,
                startSeconds = nowSeconds,
                strength = strength.coerceIn(0.35f, 1.6f)
            )
        )
    }
    val currentSpawnWave = rememberUpdatedState(spawnWave)

    val deepWater = Color(0xFF040A13)
    val midWater = Color(0xFF0A1A2E)
    val waveGlow = Color(0xFF9FD8E8)
    val waveMist = Color(0xFF4F7EA8)

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(deepWater)
            .testTag("meditation_screen")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val width = size.width.coerceAtLeast(1).toFloat()
                    val height = size.height.coerceAtLeast(1).toFloat()
                    currentSpawnWave.value(down.position, 1f)
                    if (!currentMuted.value) {
                        currentPadTouch.value(
                            down.position.x / width,
                            down.position.y / height,
                            0.25f
                        )
                    }
                    var lastPosition = down.position
                    var lastUptime = down.uptimeMillis
                    var lastSoundUptime = down.uptimeMillis
                    var travel = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val distance = (change.position - lastPosition).getDistance()
                        travel += distance
                        val dtMs = (change.uptimeMillis - lastUptime).coerceAtLeast(1L)
                        val speedPxPerMs = distance / dtMs
                        if (travel >= 56f && change.uptimeMillis - lastSoundUptime >= 650L) {
                            // Finger speed shapes the swell: slow drifts whisper, quick strokes shimmer
                            val intensity = (speedPxPerMs / 2.5f).coerceIn(0.15f, 1f)
                            currentSpawnWave.value(change.position, 0.5f + intensity)
                            if (!currentMuted.value) {
                                currentPadTouch.value(
                                    change.position.x / width,
                                    change.position.y / height,
                                    intensity
                                )
                            }
                            travel = 0f
                            lastSoundUptime = change.uptimeMillis
                        }
                        lastPosition = change.position
                        lastUptime = change.uptimeMillis
                        change.consume()
                    }
                }
            }
            .drawBehind {
                if (size.width <= 0f || size.height <= 0f) return@drawBehind

                // Still night-water backdrop
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(midWater, deepWater, Color(0xFF02060C))
                    )
                )

                drawTwinklingStars(stars, nowSeconds, waveGlow)
                drawAuroraRibbons(nowSeconds, auroraColors)

                // Slow breathing moon-glow at the heart of the pond
                val glowBreath = (sin(nowSeconds * 0.45f) * 0.5f + 0.5f)
                val glowRadius = size.minDimension * (0.42f + 0.08f * glowBreath)
                val glowCenter = Offset(size.width * 0.5f, size.height * 0.42f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            waveMist.copy(alpha = 0.10f + 0.06f * glowBreath),
                            waveMist.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = glowCenter
                )

                drawBreathingOrb(glowCenter, breath, waveGlow, waveMist)
                drawFireflies(fireflies, nowSeconds, waveGlow)

                // Expanding water waves from touches and drags
                val maxRadius = size.minDimension * 0.55f
                val crestStroke = 2.dp.toPx()
                val trailStroke = 1.1.dp.toPx()
                for (i in 0 until waves.size) {
                    val wave = waves[i]
                    val progress = ((nowSeconds - wave.startSeconds) / WAVE_LIFETIME_SECONDS)
                        .coerceIn(0f, 1f)
                    if (progress >= 1f) continue
                    val eased = 1f - (1f - progress).pow(3)
                    val fade = (1f - progress).pow(1.5f) * wave.strength
                    val center = Offset(wave.x, wave.y)
                    val crestRadius = (10.dp.toPx() + maxRadius * eased).coerceAtLeast(1f)

                    // Soft displaced-water bloom beneath the rings
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                waveGlow.copy(alpha = (0.14f * fade).coerceIn(0f, 0.3f)),
                                waveMist.copy(alpha = (0.06f * fade).coerceIn(0f, 0.16f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = crestRadius
                        ),
                        radius = crestRadius,
                        center = center
                    )
                    // Primary crest
                    drawCircle(
                        color = waveGlow.copy(alpha = (0.5f * fade).coerceIn(0f, 0.62f)),
                        radius = crestRadius,
                        center = center,
                        style = Stroke(width = crestStroke)
                    )
                    // Two trailing ripples following the crest
                    if (progress > 0.10f) {
                        drawCircle(
                            color = waveMist.copy(alpha = (0.32f * fade).coerceIn(0f, 0.42f)),
                            radius = crestRadius * 0.72f,
                            center = center,
                            style = Stroke(width = trailStroke)
                        )
                    }
                    if (progress > 0.22f) {
                        drawCircle(
                            color = waveMist.copy(alpha = (0.18f * fade).coerceIn(0f, 0.3f)),
                            radius = crestRadius * 0.46f,
                            center = center,
                            style = Stroke(width = trailStroke)
                        )
                    }
                }
            }
    ) {
        // Faint brand watermark above the night-water backdrop, behind all controls
        NephoLogoWatermark(
            modifier = Modifier.align(Alignment.Center),
            alpha = 0.05f
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("meditation_close_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.meditation_close),
                    tint = waveGlow.copy(alpha = 0.8f)
                )
            }
            Text(
                text = stringResource(R.string.meditation_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.sp
                ),
                color = waveGlow.copy(alpha = 0.85f)
            )
            IconButton(
                onClick = onOpenSoundMenu,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("meditation_sound_button")
            ) {
                Icon(
                    imageVector = if (soundSettings.muted) {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeUp
                    },
                    contentDescription = stringResource(R.string.meditation_sound_settings),
                    tint = waveGlow.copy(alpha = 0.8f)
                )
            }
        }

        Text(
            text = stringResource(
                when (breath.stage) {
                    BreathStage.IN -> R.string.meditation_breathe_in
                    BreathStage.HOLD -> R.string.meditation_breathe_hold
                    BreathStage.OUT -> R.string.meditation_breathe_out
                }
            ),
            style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 3.sp),
            color = waveGlow.copy(alpha = 0.35f + 0.4f * breath.expansion),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 72.dp)
                .testTag("meditation_breath_label")
        )

        Text(
            text = stringResource(R.string.meditation_hint),
            style = MaterialTheme.typography.bodySmall,
            color = waveMist.copy(alpha = 0.75f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 28.dp)
        )
    }
}
