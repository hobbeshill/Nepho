package com.example.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
class CalmSoundEngine(context: Context? = null) {

    private val audioManager = context?.applicationContext
        ?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val toneCache = HashMap<String, ShortArray>()
    private val cacheLock = Any()
    private val activeOneShots = AtomicInteger(0)
    private var touchCount = 0
    private var melodicIndex = Random.nextInt(SCALE.size)

    /** Pitch multiplier used by all home-screen interaction sounds. */
    @Volatile
    var homeFrequencyMultiplier: Float = 0.5f

    /** Level multiplier used by all home-screen interaction sounds. */
    @Volatile
    var homeGainMultiplier: Float = 1f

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
        val note = SCALE[melodicIndex] * homeFrequencyMultiplier
        playTone(
            freqs = floatArrayOf(note, note * 2f),
            amps = floatArrayOf(1f, 0.18f),
            durationSec = 1.4f,
            attackSec = 0.012f,
            gain = 0.10f * homeGainMultiplier
        )
        touchCount += 1
        if (touchCount % PAD_CHORD_EVERY_N_TOUCHES == 0) {
            playPadChord(melodicIndex)
        }
    }

    /** Deep ambient pad chord stacked from the same pentatonic scale as the touch tones. */
    fun playPadChord(rootIndex: Int) {
        val root = rootIndex.coerceIn(0, SCALE.lastIndex - 4)
        val register = homeFrequencyMultiplier
        playTone(
            freqs = floatArrayOf(
                SCALE[root] * 0.25f * register,
                SCALE[root] * 0.5f * register,
                SCALE[root + 2] * 0.5f * register,
                SCALE[root + 4] * 0.5f * register
            ),
            amps = floatArrayOf(0.7f, 1f, 0.8f, 0.6f),
            durationSec = 14f,
            attackSec = 0.6f,
            gain = 0.10f * homeGainMultiplier,
            releaseSec = 5f
        )
    }

    fun silence() {
        scope.coroutineContext.cancelChildren()
    }

    fun release() {
        scope.cancel()
    }

    private fun playTone(
        freqs: FloatArray,
        amps: FloatArray,
        durationSec: Float,
        attackSec: Float,
        gain: Float,
        releaseSec: Float = durationSec
    ) {
        scope.launch {
            if (activeOneShots.incrementAndGet() > MAX_CONCURRENT_TONES) {
                activeOneShots.decrementAndGet()
                return@launch
            }
            var track: AudioTrack? = null
            try {
                var samples = renderTone(freqs, amps, durationSec, attackSec, gain, releaseSec)
                val leadInMs = if (isBluetoothOutputActive()) BLUETOOTH_LEAD_IN_MS else 0
                if (leadInMs > 0) {
                    // Bluetooth sinks drop the first moments after waking, so pad with silence.
                    samples = ShortArray(SAMPLE_RATE * leadInMs / 1000) + samples
                }
                coroutineContext.ensureActive()
                track = buildStaticTrack(samples) ?: return@launch
                coroutineContext.ensureActive()
                track.play()
                delay((durationSec * 1000f).toLong() + leadInMs + 150L)
            } catch (error: IllegalStateException) {
                Log.e(TAG, "Unable to play interaction sound", error)
            } finally {
                track?.let {
                    runCatching { it.stop() }
                    it.release()
                }
                activeOneShots.decrementAndGet()
            }
        }
    }

    private fun isBluetoothOutputActive(): Boolean {
        val manager = audioManager ?: return false
        return runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            }
        }.getOrDefault(false)
    }

    private fun renderTone(
        freqs: FloatArray,
        amps: FloatArray,
        durationSec: Float,
        attackSec: Float,
        gain: Float,
        releaseSec: Float
    ): ShortArray {
        val key = buildString {
            freqs.forEach { append(it); append('|') }
            amps.forEach { append(it); append('|') }
            append(durationSec); append('|'); append(attackSec); append('|'); append(gain)
            append('|'); append(releaseSec)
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
            val attack = if (i < attackFrames) {
                val a = i.toFloat() / attackFrames
                a * a
            } else {
                1f
            }
            val remainingSeconds = (frameCount - i).toFloat() / SAMPLE_RATE
            val envelope = attack * (remainingSeconds / releaseSec).coerceIn(0f, 1f).pow(1.7f)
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
            val written = track.write(samples, 0, samples.size)
            if (written != samples.size) {
                track.release()
                throw IllegalStateException("Audio track wrote $written of ${samples.size} samples")
            }
            track
        }.onFailure { Log.e(TAG, "Unable to create interaction audio track", it) }.getOrNull()
    }

    companion object {
        internal const val SAMPLE_RATE = 22050
        internal const val MAX_CONCURRENT_TONES = 8
        internal const val MAX_CACHED_TONES = 48
        internal const val PAD_CHORD_EVERY_N_TOUCHES = 4
        internal const val BLUETOOTH_LEAD_IN_MS = 250
        private const val TAG = "CalmSoundEngine"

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
    val context = LocalContext.current
    val engine = remember { CalmSoundEngine(context) }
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
