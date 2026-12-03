package com.example.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight procedural audio engine for Nepho's calm soundscape.
 *
 * Every tone is synthesized in-process (no audio assets): gentle pentatonic touch
 * tones, soft ambient pad chords built from the same scale so everything blends
 * harmonically, and a seamlessly looping low drone for the meditation screen.
 */
class CalmSoundEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val toneCache = HashMap<String, ShortArray>()
    private val cacheLock = Any()
    private val activeOneShots = AtomicInteger(0)
    private var droneTrack: AudioTrack? = null
    private var touchCount = 0
    private var melodicIndex = Random.nextInt(SCALE.size)

    /**
     * Gentle tone for a screen touch. The note wanders softly along the pentatonic
     * scale so consecutive touches form a soothing melody; every few touches an
     * ambient pad chord of the same notes swells quietly underneath.
     */
    fun onGentleTouch() {
        val step = when (Random.nextInt(6)) {
            0 -> -2
            1, 2 -> -1
            3, 4 -> 1
            else -> 2
        }
        melodicIndex = (melodicIndex + step).coerceIn(0, SCALE.lastIndex)
        val note = SCALE[melodicIndex]
        playTone(
            freqs = floatArrayOf(note, note * 2f),
            amps = floatArrayOf(1f, 0.18f),
            durationSec = 1.4f,
            attackSec = 0.012f,
            gain = 0.10f
        )
        touchCount += 1
        if (touchCount % PAD_CHORD_EVERY_N_TOUCHES == 0) {
            playPadChord(melodicIndex)
        }
    }

    /** Soft ambient pad chord stacked from the same pentatonic scale as the touch tones. */
    fun playPadChord(rootIndex: Int) {
        val root = rootIndex.coerceIn(0, SCALE.lastIndex - 4)
        playTone(
            freqs = floatArrayOf(SCALE[root] * 0.5f, SCALE[root], SCALE[root + 2], SCALE[root + 4]),
            amps = floatArrayOf(0.7f, 1f, 0.8f, 0.6f),
            durationSec = 3.4f,
            attackSec = 0.6f,
            gain = 0.055f
        )
    }

    /**
     * Meditation pad voiced by touch position and finger speed: horizontal position
     * picks the note, vertical position picks octave and shimmer, and faster drags
     * play brighter, shorter swells.
     */
    fun playMeditationPad(xFraction: Float, yFraction: Float, intensity: Float) {
        val x = xFraction.coerceIn(0f, 1f)
        val y = yFraction.coerceIn(0f, 1f)
        val drive = intensity.coerceIn(0f, 1f)
        val idx = (x * (SCALE.size - 1)).toInt().coerceIn(0, SCALE.lastIndex)
        val base = SCALE[idx] * (if (y < 0.45f) 2f else 1f)
        val shimmer = 0.15f + 0.35f * (1f - y)
        playTone(
            freqs = floatArrayOf(base, base * 2f, base * 3f),
            amps = floatArrayOf(1f, shimmer, shimmer * 0.3f),
            durationSec = 2.6f - 1.2f * drive,
            attackSec = 0.18f,
            gain = 0.05f + 0.07f * drive
        )
    }

    /** Starts the constant low meditation drone (A2 + E3 + A3) if not already sounding. */
    fun startDrone() {
        scope.launch {
            synchronized(this@CalmSoundEngine) {
                if (droneTrack != null) return@launch
            }
            val samples = renderLoopingDrone()
            val track = buildStaticTrack(samples, loop = true) ?: return@launch
            val shouldPlay = synchronized(this@CalmSoundEngine) {
                if (droneTrack == null) {
                    droneTrack = track
                    true
                } else {
                    false
                }
            }
            if (shouldPlay) {
                runCatching { track.play() }
            } else {
                track.release()
            }
        }
    }

    fun stopDrone() {
        synchronized(this) {
            droneTrack?.let { track ->
                runCatching { track.stop() }
                runCatching { track.release() }
            }
            droneTrack = null
        }
    }

    fun release() {
        stopDrone()
        scope.cancel()
    }

    private fun playTone(
        freqs: FloatArray,
        amps: FloatArray,
        durationSec: Float,
        attackSec: Float,
        gain: Float
    ) {
        if (activeOneShots.get() >= MAX_CONCURRENT_TONES) return
        activeOneShots.incrementAndGet()
        scope.launch {
            try {
                val samples = renderTone(freqs, amps, durationSec, attackSec, gain)
                val track = buildStaticTrack(samples) ?: return@launch
                runCatching { track.play() }
                delay((durationSec * 1000f).toLong() + 150L)
                runCatching { track.stop() }
                runCatching { track.release() }
            } catch (_: Exception) {
                // Ambience is strictly best-effort; never let audio failures surface
            } finally {
                activeOneShots.decrementAndGet()
            }
        }
    }

    private fun renderTone(
        freqs: FloatArray,
        amps: FloatArray,
        durationSec: Float,
        attackSec: Float,
        gain: Float
    ): ShortArray {
        val key = buildString {
            freqs.forEach { append(it); append('|') }
            append(durationSec); append('|'); append(attackSec); append('|'); append(gain)
        }
        synchronized(cacheLock) { toneCache[key]?.let { return it } }

        val frameCount = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val attackFrames = (SAMPLE_RATE * attackSec).toInt().coerceAtLeast(1)
        val ampSum = amps.sum().coerceAtLeast(0.0001f)
        val out = ShortArray(frameCount)
        val twoPi = 2.0 * PI
        for (i in 0 until frameCount) {
            var sample = 0.0
            for (p in freqs.indices) {
                sample += amps[p] * sin(twoPi * freqs[p] * i / SAMPLE_RATE)
            }
            sample /= ampSum
            val t = i.toFloat() / frameCount
            val attack = if (i < attackFrames) {
                val a = i.toFloat() / attackFrames
                a * a
            } else {
                1f
            }
            val envelope = attack * (1f - t).pow(1.7f)
            out[i] = (sample * envelope * gain * Short.MAX_VALUE)
                .toInt()
                .coerceIn(-32767, 32767)
                .toShort()
        }
        synchronized(cacheLock) {
            if (toneCache.size > MAX_CACHED_TONES) toneCache.clear()
            toneCache[key] = out
        }
        return out
    }

    /**
     * Two-second drone buffer whose partials all complete whole cycles within the
     * buffer (frequencies are multiples of 0.5 Hz), so looping is perfectly seamless.
     */
    private fun renderLoopingDrone(): ShortArray {
        val frameCount = SAMPLE_RATE * 2
        val freqs = floatArrayOf(110f, 165f, 220f)
        val amps = floatArrayOf(1f, 0.5f, 0.35f)
        val ampSum = amps.sum()
        val out = ShortArray(frameCount)
        val twoPi = 2.0 * PI
        for (i in 0 until frameCount) {
            var sample = 0.0
            for (p in freqs.indices) {
                sample += amps[p] * sin(twoPi * freqs[p] * i / SAMPLE_RATE)
            }
            sample /= ampSum
            // Slow 0.5 Hz breathing tremolo: exactly one cycle per loop, keeping the seam silent
            val breathe = 0.85 + 0.15 * sin(twoPi * 0.5 * i / SAMPLE_RATE)
            out[i] = (sample * breathe * DRONE_GAIN * Short.MAX_VALUE)
                .toInt()
                .coerceIn(-32767, 32767)
                .toShort()
        }
        return out
    }

    private fun buildStaticTrack(samples: ShortArray, loop: Boolean = false): AudioTrack? {
        return runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track.write(samples, 0, samples.size)
            if (loop) {
                track.setLoopPoints(0, samples.size, -1)
            }
            track
        }.getOrNull()
    }

    companion object {
        internal const val SAMPLE_RATE = 22050
        internal const val MAX_CONCURRENT_TONES = 8
        internal const val MAX_CACHED_TONES = 48
        internal const val PAD_CHORD_EVERY_N_TOUCHES = 4
        private const val DRONE_GAIN = 0.07f

        /** A-major pentatonic across two octaves: every note blends with every other. */
        internal val SCALE = floatArrayOf(
            220.00f, 246.94f, 277.18f, 329.63f, 369.99f,
            440.00f, 493.88f, 554.37f, 659.26f, 739.99f
        )
    }
}

/** Remembers a [CalmSoundEngine] scoped to composition and releases it on exit. */
@Composable
fun rememberCalmSoundEngine(): CalmSoundEngine {
    val engine = remember { CalmSoundEngine() }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }
    return engine
}

/**
 * Passively observes pointer downs on [PointerEventPass.Initial] without consuming
 * them (scrolling, taps, and swipes stay untouched) and plays a gentle soothing tone
 * for every touch while [enabled] is true.
 */
fun Modifier.calmTouchSounds(
    engine: CalmSoundEngine,
    enabled: Boolean
): Modifier = composed {
    val currentEnabled = rememberUpdatedState(enabled)
    pointerInput(engine) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!currentEnabled.value) continue
                for (change in event.changes) {
                    if (change.pressed && !change.previousPressed) {
                        engine.onGentleTouch()
                    }
                }
            }
        }
    }
}
