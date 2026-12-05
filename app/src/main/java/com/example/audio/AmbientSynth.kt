package com.example.audio

import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random
import java.util.concurrent.ArrayBlockingQueue

/**
 * Pure-Kotlin streaming synthesizer for Nepho's deep ambient soundscape.
 *
 * Renders slowly breathing pad chords optionally layered with softened white or
 * brown noise. The octave setting changes both the pad pitch and noise spectrum;
 * the pads and the noise layer each have their own independent volume, and the
 * noise layer additionally has its own octave shift.
 * All level and chord changes are smoothed per-sample, so settings can be updated
 * live without clicks. Contains no Android dependencies and is fully unit-testable;
 * [AmbientSoundService] feeds its output into an [android.media.AudioTrack].
 */
class AmbientSynth(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    initialSettings: AmbientSoundSettings = AmbientSoundSettings(),
    private val random: Random = Random(System.nanoTime())
) {

    /** One bank of sine partials voicing a single chord, fading toward [targetGain]. */
    private class ChordVoice(partialCount: Int) {
        val freqs = FloatArray(partialCount)
        val amps = FloatArray(partialCount)
        val phases = DoubleArray(partialCount)
        var gain = 0.0
        var targetGain = 0.0
    }

    @Volatile
    private var pendingSettings: AmbientSoundSettings = initialSettings

    private var appliedSettings: AmbientSoundSettings = initialSettings

    private val voiceA = ChordVoice(PARTIALS_PER_CHORD)
    private val voiceB = ChordVoice(PARTIALS_PER_CHORD)
    private var activeVoiceIsA = true
    private var chordIndex = -1
    private var framesUntilChordChange = 0
    private data class PadRequest(val x: Float, val y: Float, val intensity: Float)
    private class TouchPad(val frequencies: DoubleArray, val gain: Double) {
        val phases = DoubleArray(frequencies.size)
        var frame = 0
    }

    private val pendingPads = ArrayBlockingQueue<PadRequest>(MAX_TOUCH_PADS)
    private val touchPads = mutableListOf<TouchPad>()

    /** Queues a sustained chord for mixing on the audio thread, not a separate AudioTrack. */
    fun playMeditationPad(xFraction: Float, yFraction: Float, intensity: Float) {
        pendingPads.offer(PadRequest(xFraction.coerceIn(0f, 1f), yFraction.coerceIn(0f, 1f), intensity.coerceIn(0f, 1f)))
    }

    /** Read only by the service's audio render loop. */
    val hasTouchPads: Boolean
        get() = touchPads.isNotEmpty() || pendingPads.isNotEmpty()

    private var padGain = 0.0
    private var whiteGain = 0.0
    private var brownGain = 0.0
    private var noiseState = 0.0
    private var brownState = 0.0
    private var dcState = 0.0
    private var breathePhase = 0.0

    // Per-sample one-pole smoothing coefficients derived from the sample rate
    private val chordFadeCoeff = onePoleCoeff(CHORD_FADE_SECONDS)
    private val levelFadeCoeff = onePoleCoeff(LEVEL_FADE_SECONDS)

    /** Thread-safe: queues new settings that take effect at the next rendered buffer. */
    fun updateSettings(settings: AmbientSoundSettings) {
        pendingSettings = settings
    }

    /** Fills [buffer] with the next frames of the soundscape. */
    fun renderInto(buffer: ShortArray) {
        applyPendingSettings()
        while (true) {
            val request = pendingPads.poll() ?: break
            if (appliedSettings.muted || touchPads.size >= MAX_TOUCH_PADS) continue
            val index = (request.x * 4).toInt()
            val root = TOUCH_NOTES[index]
            val frequencies = doubleArrayOf(root * 0.5, root, TOUCH_NOTES[index + 2], TOUCH_NOTES[index + 3], root * 2)
            touchPads.add(TouchPad(frequencies, 0.13 + request.intensity * 0.06 + (1 - request.y) * 0.02))
        }
        val breatheStep = 2.0 * PI * BREATHE_HZ / sampleRate
        val noiseMultiplier = appliedSettings.noiseFrequencyMultiplier
        val whiteCoeff = filterCoeff(600.0 * noiseMultiplier)
        val brownCoeff = filterCoeff(90.0 * noiseMultiplier)
        // DC blocker tracks the noise octave so deep settings stay audible
        val dcCoeff = filterCoeff(18.0 * noiseMultiplier)
        for (i in buffer.indices) {
            if (framesUntilChordChange-- <= 0) {
                advanceChord()
            }

            padGain += (padTarget() - padGain) * levelFadeCoeff
            whiteGain += (whiteTarget() - whiteGain) * levelFadeCoeff
            brownGain += (brownTarget() - brownGain) * levelFadeCoeff

            var sample = 0.0
            if (padGain > SILENCE_FLOOR) {
                breathePhase += breatheStep
                val breathe = 0.82 + 0.18 * sin(breathePhase)
                sample += (sampleVoice(voiceA) + sampleVoice(voiceB)) * padGain * breathe
            }
            if (whiteGain > SILENCE_FLOOR || brownGain > SILENCE_FLOOR) {
                val white = random.nextDouble() * 2.0 - 1.0
                noiseState += (white - noiseState) * whiteCoeff
                brownState += (white - brownState) * brownCoeff
                dcState += (brownState - dcState) * dcCoeff
                sample += noiseState * WHITE_MAKEUP * whiteGain +
                    (brownState - dcState) * BROWN_MAKEUP * brownGain
            }
            sample += sampleTouchPads(appliedSettings.touchFrequencyMultiplier) * appliedSettings.touchGain

            buffer[i] = (tanh(sample) * Short.MAX_VALUE)
                .toInt()
                .coerceIn(-32767, 32767)
                .toShort()
        }
    }

    private fun sampleTouchPads(frequencyMultiplier: Float): Double {
        var mixed = 0.0
        val step = 2 * PI * frequencyMultiplier / sampleRate
        var index = touchPads.lastIndex
        while (index >= 0) {
            val pad = touchPads[index]
            val seconds = pad.frame++.toDouble() / sampleRate
            if (seconds >= TOUCH_PAD_SECONDS) {
                touchPads.removeAt(index--)
                continue
            }
            val attack = (seconds / 0.35).coerceIn(0.0, 1.0)
            val release = ((TOUCH_PAD_SECONDS - seconds) / 5.0).coerceIn(0.0, 1.0)
            val envelope = sin(attack * PI / 2) * sin(release * PI / 2)
            var sample = 0.0
            for (p in pad.frequencies.indices) {
                pad.phases[p] += step * pad.frequencies[p]
                val phase = pad.phases[p]
                sample += (sin(phase) + 0.35 * sin(phase * 2) + 0.2 * sin(phase * 4)) / 1.55
            }
            mixed += sample / pad.frequencies.size * pad.gain * envelope
            index--
        }
        return mixed
    }

    private fun applyPendingSettings() {
        val next = pendingSettings
        if (next == appliedSettings) return
        val registerChanged = next.octaveShift != appliedSettings.octaveShift ||
            next.padOctaveShift != appliedSettings.padOctaveShift
        appliedSettings = next
        if (next.muted) {
            touchPads.clear()
            pendingPads.clear()
        }
        if (registerChanged) {
            // Re-strike the current chord at the new register with a smooth crossfade
            chordIndex -= 1
            framesUntilChordChange = 0
        }
    }

    private fun padTarget(): Double =
        if (!appliedSettings.muted && appliedSettings.padsEnabled) {
            PAD_GAIN * appliedSettings.padGain
        } else 0.0

    private fun whiteTarget(): Double =
        if (!appliedSettings.muted && appliedSettings.noiseType == AmbientNoiseType.WHITE) {
            WHITE_GAIN * appliedSettings.noiseGain
        } else 0.0

    private fun brownTarget(): Double =
        if (!appliedSettings.muted && appliedSettings.noiseType == AmbientNoiseType.BROWN) {
            BROWN_GAIN * appliedSettings.noiseGain
        } else 0.0

    private fun sampleVoice(voice: ChordVoice): Double {
        voice.gain += (voice.targetGain - voice.gain) * chordFadeCoeff
        if (voice.gain <= SILENCE_FLOOR && voice.targetGain == 0.0) return 0.0
        var out = 0.0
        val step = 2.0 * PI / sampleRate
        for (p in voice.freqs.indices) {
            voice.phases[p] += step * voice.freqs[p]
            val phase = voice.phases[p]
            out += voice.amps[p] * (sin(phase) + 0.25 * sin(2 * phase) + 0.12 * sin(4 * phase))
        }
        return out * voice.gain / (PARTIAL_AMP_SUM * 1.37)
    }

    private fun advanceChord() {
        chordIndex = (chordIndex + 1).mod(CHORDS.size)
        framesUntilChordChange = (CHORD_HOLD_SECONDS * sampleRate).toInt()
        val incoming = if (activeVoiceIsA) voiceB else voiceA
        val outgoing = if (activeVoiceIsA) voiceA else voiceB
        activeVoiceIsA = !activeVoiceIsA

        val register = appliedSettings.tonalFrequencyMultiplier
        val chord = CHORDS[chordIndex]
        // Sub-octave root plus the chord tones, every amplitude falling with height
        incoming.freqs[0] = chord[0] * 0.5f * register
        incoming.amps[0] = 0.55f
        for (p in chord.indices) {
            incoming.freqs[p + 1] = chord[p] * register
            incoming.amps[p + 1] = CHORD_TONE_AMPS[p]
        }
        incoming.targetGain = 1.0
        outgoing.targetGain = 0.0
    }

    private fun onePoleCoeff(seconds: Double): Double =
        1.0 - exp(-1.0 / (seconds * sampleRate))

    private fun filterCoeff(frequency: Double): Double =
        1.0 - exp(-2.0 * PI * frequency.coerceAtMost(sampleRate * 0.4) / sampleRate)

    companion object {
        const val DEFAULT_SAMPLE_RATE = 22050

        private const val PARTIALS_PER_CHORD = 5
        private const val CHORD_HOLD_SECONDS = 30.0
        private const val CHORD_FADE_SECONDS = 1.5
        private const val LEVEL_FADE_SECONDS = 0.5
        private const val BREATHE_HZ = 0.055
        private const val PAD_GAIN = 0.30
        private const val WHITE_GAIN = 0.035
        private const val BROWN_GAIN = 0.04
        private const val WHITE_MAKEUP = 2.0
        private const val BROWN_MAKEUP = 4.0
        private const val SILENCE_FLOOR = 1e-4
        private const val MAX_TOUCH_PADS = 24
        private const val TOUCH_PAD_SECONDS = 14.0
        private val TOUCH_NOTES = doubleArrayOf(110.0, 123.47, 138.59, 164.81, 185.0, 220.0, 246.94, 277.18)

        private val CHORD_TONE_AMPS = floatArrayOf(1f, 0.8f, 0.6f, 0.35f)
        private val PARTIAL_AMP_SUM = 0.55 + CHORD_TONE_AMPS.sum()

        /**
         * Gentle A → F#m → D → E progression, with bass-register roots.
         */
        private val CHORDS = arrayOf(
            floatArrayOf(110.00f, 164.81f, 220.00f, 277.18f), // A:  A2 E3 A3 C#4
            floatArrayOf(92.50f, 138.59f, 185.00f, 220.00f),  // F#m: F#2 C#3 F#3 A3
            floatArrayOf(73.42f, 110.00f, 146.83f, 220.00f),  // D:  D2 A2 D3 A3
            floatArrayOf(82.41f, 123.47f, 164.81f, 246.94f)   // E:  E2 B2 E3 B3
        )
    }
}
