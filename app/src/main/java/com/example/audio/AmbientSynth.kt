package com.example.audio

import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-Kotlin streaming synthesizer for Nepho's deep ambient soundscape.
 *
 * Renders an endless bed of very low, slowly breathing pad chords (a gentle
 * A–F#m–D–E progression voiced entirely in the bass register, so every chord is a
 * near relative of the others) optionally layered with white or brown noise.
 * All level and chord changes are smoothed per-sample, so settings can be updated
 * live without clicks. Contains no Android dependencies and is fully unit-testable;
 * [AmbientSoundService] feeds its output into an [android.media.AudioTrack].
 */
class AmbientSynth(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    initialSettings: AmbientSoundSettings = AmbientSoundSettings()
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

    private var padGain = 0.0
    private var whiteGain = 0.0
    private var brownGain = 0.0
    private var brownState = 0.0
    private var breathePhase = 0.0
    private val random = Random(System.nanoTime())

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
        val breatheStep = 2.0 * PI * BREATHE_HZ / sampleRate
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
                // Leaky integrator turns white noise into deep rumbling brown noise
                brownState = (brownState + 0.02 * white) / 1.02
                sample += white * whiteGain + brownState * BROWN_MAKEUP * brownGain
            }

            buffer[i] = (sample * Short.MAX_VALUE)
                .toInt()
                .coerceIn(-32767, 32767)
                .toShort()
        }
    }

    private fun applyPendingSettings() {
        val next = pendingSettings
        if (next == appliedSettings) return
        val registerChanged = next.padRegister != appliedSettings.padRegister
        appliedSettings = next
        if (registerChanged) {
            // Re-strike the current chord at the new register with a smooth crossfade
            chordIndex -= 1
            framesUntilChordChange = 0
        }
    }

    private fun padTarget(): Double = if (appliedSettings.padsEnabled) PAD_GAIN else 0.0

    private fun whiteTarget(): Double =
        if (appliedSettings.noiseType == AmbientNoiseType.WHITE) WHITE_GAIN else 0.0

    private fun brownTarget(): Double =
        if (appliedSettings.noiseType == AmbientNoiseType.BROWN) BROWN_GAIN else 0.0

    private fun sampleVoice(voice: ChordVoice): Double {
        voice.gain += (voice.targetGain - voice.gain) * chordFadeCoeff
        if (voice.gain <= SILENCE_FLOOR && voice.targetGain == 0.0) return 0.0
        var out = 0.0
        val step = 2.0 * PI / sampleRate
        for (p in voice.freqs.indices) {
            voice.phases[p] += step * voice.freqs[p]
            out += voice.amps[p] * sin(voice.phases[p])
        }
        return out * voice.gain / PARTIAL_AMP_SUM
    }

    private fun advanceChord() {
        chordIndex = (chordIndex + 1).mod(CHORDS.size)
        framesUntilChordChange = (CHORD_HOLD_SECONDS * sampleRate).toInt()
        val incoming = if (activeVoiceIsA) voiceB else voiceA
        val outgoing = if (activeVoiceIsA) voiceA else voiceB
        activeVoiceIsA = !activeVoiceIsA

        val register = appliedSettings.padRegister.frequencyMultiplier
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

    companion object {
        const val DEFAULT_SAMPLE_RATE = 22050

        private const val PARTIALS_PER_CHORD = 5
        private const val CHORD_HOLD_SECONDS = 18.0
        private const val CHORD_FADE_SECONDS = 4.0
        private const val LEVEL_FADE_SECONDS = 1.2
        private const val BREATHE_HZ = 0.055
        private const val PAD_GAIN = 0.16
        private const val WHITE_GAIN = 0.045
        private const val BROWN_GAIN = 0.11
        private const val BROWN_MAKEUP = 4.0
        private const val SILENCE_FLOOR = 1e-4

        private val CHORD_TONE_AMPS = floatArrayOf(1f, 0.8f, 0.6f, 0.35f)
        private val PARTIAL_AMP_SUM = 0.55 + CHORD_TONE_AMPS.sum()

        /**
         * Gentle A → F#m → D → E progression voiced at the LOW register
         * (roots A2 down to D2); DEEP and DEEPEST shift everything further down by
         * whole octaves, so no partial ever rises above ~277 Hz.
         */
        private val CHORDS = arrayOf(
            floatArrayOf(110.00f, 164.81f, 220.00f, 277.18f), // A:  A2 E3 A3 C#4
            floatArrayOf(92.50f, 138.59f, 185.00f, 220.00f),  // F#m: F#2 C#3 F#3 A3
            floatArrayOf(73.42f, 110.00f, 146.83f, 220.00f),  // D:  D2 A2 D3 A3
            floatArrayOf(82.41f, 123.47f, 164.81f, 246.94f)   // E:  E2 B2 E3 B3
        )
    }
}
