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
import com.example.data.local.AmbientPadRegister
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
 * Lightweight procedural audio engine for Nepho's calm interaction sounds.
 *
 * Every tone is synthesized in-process (no audio assets): gentle pentatonic touch
 * tones and soft, deep ambient pad chords built from the same scale so everything
 * blends harmonically. The continuous pad-and-noise soundscape lives in
 * [com.example.audio.AmbientSoundService] so it can keep playing with the screen off.
 */
class CalmSoundEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val toneCache = HashMap<String, ShortArray>()
    private val cacheLock = Any()
    private val activeOneShots = AtomicInteger(0)
    private var touchCount = 0
    private var melodicIndex = Random.nextInt(SCALE.size)

    /** Register used to voice the ambient pad chords woven under home-screen touches. */
    @Volatile
    var homePadRegister: AmbientPadRegister = AmbientPadRegister.DEEP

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

    /** Deep ambient pad chord stacked from the same pentatonic scale as the touch tones. */
    fun playPadChord(rootIndex: Int) {
        val root = rootIndex.coerceIn(0, SCALE.lastIndex - 4)
        val register = homePadRegister.frequencyMultiplier
        playTone(
            freqs = floatArrayOf(
                SCALE[root] * 0.25f * register,
                SCALE[root] * 0.5f * register,
                SCALE[root + 2] * 0.5f * register,
                SCALE[root + 4] * 0.5f * register
            ),
            amps = floatArrayOf(0.7f, 1f, 0.8f, 0.6f),
            durationSec = 3.4f,
            attackSec = 0.6f,
            gain = 0.055f
        )
    }

    /**
     * Deep meditation pad voiced by touch position and finger speed: horizontal
     * position picks the note from a low pentatonic scale, vertical position blends
     * in a touch of warmth, and faster drags swell louder — never brighter. All
     * voicing stays in the bass register (no high notes), shifted by [register].
     */
    fun playMeditationPad(
        xFraction: Float,
        yFraction: Float,
        intensity: Float,
        register: AmbientPadRegister = AmbientPadRegister.DEEP
    ) {
        val x = xFraction.coerceIn(0f, 1f)
        val y = yFraction.coerceIn(0f, 1f)
        val drive = intensity.coerceIn(0f, 1f)
        val idx = (x * (MEDITATION_SCALE.size - 1)).toInt().coerceIn(0, MEDITATION_SCALE.lastIndex)
        val base = MEDITATION_SCALE[idx] * register.frequencyMultiplier
        // Higher on the screen adds only a whisper of the octave — warmth, not shimmer
        val warmth = 0.08f + 0.22f * (1f - y)
        playTone(
            freqs = floatArrayOf(base * 0.5f, base, base * 2f),
            amps = floatArrayOf(0.7f, 1f, warmth),
            durationSec = 3.2f - 1.2f * drive,
            attackSec = 0.22f,
            gain = 0.05f + 0.07f * drive
        )
    }

    fun release() {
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

    private fun buildStaticTrack(samples: ShortArray): AudioTrack? {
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
            track
        }.getOrNull()
    }

    companion object {
        internal const val SAMPLE_RATE = 22050
        internal const val MAX_CONCURRENT_TONES = 8
        internal const val MAX_CACHED_TONES = 48
        internal const val PAD_CHORD_EVERY_N_TOUCHES = 4

        /** A-major pentatonic across two octaves: every note blends with every other. */
        internal val SCALE = floatArrayOf(
            220.00f, 246.94f, 277.18f, 329.63f, 369.99f,
            440.00f, 493.88f, 554.37f, 659.26f, 739.99f
        )

        /**
         * Low A-major pentatonic octave (A2–F#3) for meditation touch pads; the
         * register setting shifts it further down, so voicing never turns shrill.
         */
        internal val MEDITATION_SCALE = floatArrayOf(
            110.00f, 123.47f, 138.59f, 164.81f, 185.00f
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
