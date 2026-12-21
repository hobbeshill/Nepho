package com.example.audio

import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random
import java.util.concurrent.ArrayBlockingQueue

/**
 * Pure-Kotlin streaming synthesizer for Nepho's deep ambient soundscape.
 *
 * Renders slowly breathing pad chords optionally layered with a noise bed (white,
 * pink, brown, or synthesized rain, ocean, and wind textures) and occasional
 * singing-bowl strikes. The octave setting changes the pad pitch, bowl pitch, and
 * noise spectrum; the pads, noise, and bowls each have their own independent volume,
 * and the noise layer additionally has its own octave shift.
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

    private class Bowl(val fundamental: Double, val gain: Double) {
        val phases = DoubleArray(BOWL_PARTIAL_RATIOS.size + 1)
        var frame = 0
    }

    private val bowls = mutableListOf<Bowl>()
    private var framesUntilBowl = 0

    private val pendingPads = ArrayBlockingQueue<PadRequest>(MAX_TOUCH_PADS)
    private val touchPads = mutableListOf<TouchPad>()

    /** Queues a sustained chord for mixing on the audio thread, not a separate AudioTrack. */
    fun playMeditationPad(xFraction: Float, yFraction: Float, intensity: Float) {
        pendingPads.offer(PadRequest(xFraction.coerceIn(0f, 1f), yFraction.coerceIn(0f, 1f), intensity.coerceIn(0f, 1f)))
    }

    /** Read only by the service's audio render loop. */
    val hasTouchPads: Boolean
        get() = touchPads.isNotEmpty() || pendingPads.isNotEmpty() || bowls.isNotEmpty()

    private var padGain = 0.0
    private val noiseGains = DoubleArray(AmbientNoiseType.entries.size)
    private var noiseState = 0.0
    private var brownState = 0.0
    private var dcState = 0.0
    private val pinkTaps = DoubleArray(7)
    private var pinkState = 0.0
    private var hissHigh = 0.0
    private var hissMid = 0.0
    private var oceanState = 0.0
    private var windLow = 0.0
    private var windBand = 0.0
    private var swellPhaseA = 0.0
    private var swellPhaseB = 1.0
    private var windPhaseA = 0.0
    private var windPhaseB = 2.0
    private var gustPhaseA = 0.0
    private var gustPhaseB = 3.0
    private val dropFreqStep = DoubleArray(MAX_DROPS)
    private val dropPhase = DoubleArray(MAX_DROPS)
    private val dropEnv = DoubleArray(MAX_DROPS)
    private var breathePhase = 0.0

    // Per-sample one-pole smoothing coefficients derived from the sample rate
    private val chordFadeCoeff = onePoleCoeff(CHORD_FADE_SECONDS)
    private val levelFadeCoeff = onePoleCoeff(LEVEL_FADE_SECONDS)
    private val dropDecay = exp(-1.0 / (0.012 * sampleRate))
    private var bowlStruck = false

    /** Thread-safe: queues new settings that take effect at the next rendered buffer. */
    fun updateSettings(settings: AmbientSoundSettings) {
        pendingSettings = settings
    }

    /** Fills [buffer] with the next frames of the soundscape. */
    fun renderInto(buffer: ShortArray) {
        applyPendingSettings()
        val bowlsActive = updateBowlSchedule(buffer.size)
        while (true) {
            val request = pendingPads.poll() ?: break
            if (appliedSettings.muted || touchPads.size >= MAX_TOUCH_PADS) continue
            val index = (request.x * 4).toInt()
            val root = TOUCH_NOTES[index]
            val frequencies = doubleArrayOf(root * 0.5, root, TOUCH_NOTES[index + 2], TOUCH_NOTES[index + 3], root * 2)
            touchPads.add(TouchPad(frequencies, 0.13 + request.intensity * 0.06 + (1 - request.y) * 0.02))
        }
        val breatheStep = 2.0 * PI * BREATHE_HZ / sampleRate
        val noiseMultiplier = appliedSettings.noiseFrequencyMultiplier.toDouble()
        val whiteCoeff = filterCoeff(600.0 * noiseMultiplier)
        val brownCoeff = filterCoeff(90.0 * noiseMultiplier)
        // DC blocker tracks the noise octave so deep settings stay audible
        val dcCoeff = filterCoeff(18.0 * noiseMultiplier)
        val pinkCoeff = filterCoeff(3000.0 * noiseMultiplier)
        val hissHighCoeff = filterCoeff(5000.0 * noiseMultiplier)
        val hissMidCoeff = filterCoeff(1200.0 * noiseMultiplier)
        val dropChance = RAIN_DROPS_PER_SECOND / sampleRate
        val swellStepA = 2.0 * PI * 0.075 / sampleRate
        val swellStepB = 2.0 * PI * 0.031 / sampleRate
        val windStepA = 2.0 * PI * 0.07 / sampleRate
        val windStepB = 2.0 * PI * 0.031 / sampleRate
        val gustStepA = 2.0 * PI * 0.05 / sampleRate
        val gustStepB = 2.0 * PI * 0.017 / sampleRate
        val activeNoise = appliedSettings.noiseType.ordinal
        for (i in buffer.indices) {
            if (framesUntilChordChange-- <= 0) {
                advanceChord()
            }

            padGain += (padTarget() - padGain) * levelFadeCoeff
            var noiseAudible = false
            for (n in noiseGains.indices) {
                noiseGains[n] += (noiseTarget(n, activeNoise) - noiseGains[n]) * levelFadeCoeff
                if (noiseGains[n] > SILENCE_FLOOR) noiseAudible = true
            }

            var sample = 0.0
            if (padGain > SILENCE_FLOOR) {
                breathePhase += breatheStep
                val breathe = 0.82 + 0.18 * sin(breathePhase)
                sample += (sampleVoice(voiceA) + sampleVoice(voiceB)) * padGain * breathe
            }
            if (noiseAudible) {
                val white = random.nextDouble() * 2.0 - 1.0
                noiseState += (white - noiseState) * whiteCoeff
                brownState += (white - brownState) * brownCoeff
                dcState += (brownState - dcState) * dcCoeff
                sample += (brownState - dcState) * BROWN_MAKEUP * noiseGains[AmbientNoiseType.BROWN.ordinal]

                val pinkGain = noiseGains[AmbientNoiseType.PINK.ordinal]
                if (pinkGain > SILENCE_FLOOR) {
                    pinkState += (nextPink(white) - pinkState) * pinkCoeff
                    sample += pinkState * PINK_MAKEUP * pinkGain
                }

                val whiteGain = noiseGains[AmbientNoiseType.WHITE.ordinal]
                if (whiteGain > SILENCE_FLOOR) sample += white * WHITE_MAKEUP * whiteGain

                val rainGain = noiseGains[AmbientNoiseType.RAIN.ordinal]
                val oceanGain = noiseGains[AmbientNoiseType.OCEAN.ordinal]
                if (rainGain > SILENCE_FLOOR || oceanGain > SILENCE_FLOOR) {
                    hissHigh += (white - hissHigh) * hissHighCoeff
                    hissMid += (hissHigh - hissMid) * hissMidCoeff
                }
                if (rainGain > SILENCE_FLOOR) {
                    sample += (hissHigh - hissMid + nextRainDrops(dropChance, noiseMultiplier)) *
                        RAIN_MAKEUP * rainGain
                }
                if (oceanGain > SILENCE_FLOOR) {
                    swellPhaseA += swellStepA
                    swellPhaseB += swellStepB
                    val swell = (0.5 + 0.5 * (0.65 * sin(swellPhaseA) + 0.35 * sin(swellPhaseB)))
                        .coerceIn(0.0, 1.0)
                    // Brighter, louder water on the crest of each swell, with foam hiss on top
                    oceanState += (white - oceanState) * filterCoeff((250.0 + 700.0 * swell) * noiseMultiplier)
                    val foam = (hissHigh - noiseState) * 0.35 * swell.pow(3)
                    sample += (oceanState * (0.2 + 0.8 * swell.pow(1.5)) + foam) * OCEAN_MAKEUP * oceanGain
                }

                val windGain = noiseGains[AmbientNoiseType.WIND.ordinal]
                if (windGain > SILENCE_FLOOR) {
                    windPhaseA += windStepA
                    windPhaseB += windStepB
                    gustPhaseA += gustStepA
                    gustPhaseB += gustStepB
                    val centre = max(140.0, 350.0 + 250.0 * sin(windPhaseA) + 120.0 * sin(windPhaseB)) *
                        noiseMultiplier
                    val f1 = 2.0 * sin(PI * centre.coerceAtMost(sampleRate * 0.2) / sampleRate)
                    windLow += f1 * windBand
                    val high = white - windLow - WIND_DAMPING * windBand
                    windBand += f1 * high
                    val gust = (0.5 + 0.5 * (0.6 * sin(gustPhaseA) + 0.4 * sin(gustPhaseB))).pow(1.5)
                    sample += windBand * (0.35 + 0.65 * gust) * WIND_MAKEUP * windGain
                }
            }
            if (bowlsActive) sample += sampleBowls()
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

    private fun nextPink(white: Double): Double {
        val t = pinkTaps
        t[0] = 0.99886 * t[0] + white * 0.0555179
        t[1] = 0.99332 * t[1] + white * 0.0750759
        t[2] = 0.96900 * t[2] + white * 0.1538520
        t[3] = 0.86650 * t[3] + white * 0.3104856
        t[4] = 0.55000 * t[4] + white * 0.5329522
        t[5] = -0.7616 * t[5] - white * 0.0168980
        val pink = (t[0] + t[1] + t[2] + t[3] + t[4] + t[5] + t[6] + white * 0.5362) * 0.11
        t[6] = white * 0.115926
        return pink
    }

    /** Sparse, short, pitched droplets that sit on top of the rain hiss. */
    private fun nextRainDrops(chance: Double, pitchMultiplier: Double): Double {
        if (random.nextDouble() < chance) {
            val slot = dropEnv.indices.firstOrNull { dropEnv[it] < 0.01 }
            if (slot != null) {
                val frequency = (1800.0 + random.nextDouble() * 2600.0) * pitchMultiplier
                dropFreqStep[slot] = 2.0 * PI * frequency.coerceAtMost(sampleRate * 0.4) / sampleRate
                dropPhase[slot] = 0.0
                dropEnv[slot] = 0.25 + random.nextDouble() * 0.5
            }
        }
        var mixed = 0.0
        for (d in dropEnv.indices) {
            if (dropEnv[d] < 0.0005) continue
            dropPhase[d] += dropFreqStep[d]
            mixed += sin(dropPhase[d]) * dropEnv[d]
            dropEnv[d] *= dropDecay
        }
        return mixed * 0.5
    }

    /** Schedules bowl strikes; returns true while any bowl is ringing or may strike. */
    private fun updateBowlSchedule(frames: Int): Boolean {
        val settings = appliedSettings
        if (settings.muted) bowls.clear()
        if (settings.muted || !settings.bowlsEnabled || settings.bowlGain <= 0f) return bowls.isNotEmpty()
        if (!bowlStruck) {
            // First strike lands shortly after the layer is switched on
            bowlStruck = true
            framesUntilBowl = (2.0 * sampleRate).toInt()
        }
        framesUntilBowl -= frames
        if (framesUntilBowl <= 0) {
            if (bowls.size < MAX_BOWLS) {
                val note = BOWL_NOTES[random.nextInt(BOWL_NOTES.size)]
                bowls.add(Bowl(note * 4.0 * settings.tonalFrequencyMultiplier, BOWL_GAIN * settings.bowlGain))
            }
            framesUntilBowl = ((BOWL_MIN_GAP_SECONDS + random.nextDouble() * BOWL_GAP_SPREAD_SECONDS) * sampleRate).toInt()
        }
        return true
    }

    private fun sampleBowls(): Double {
        var mixed = 0.0
        val step = 2.0 * PI / sampleRate
        var index = bowls.lastIndex
        while (index >= 0) {
            val bowl = bowls[index]
            val seconds = bowl.frame++.toDouble() / sampleRate
            if (seconds >= BOWL_SECONDS) {
                bowls.removeAt(index--)
                continue
            }
            val attack = (seconds / 0.01).coerceAtMost(1.0)
            var sample = 0.0
            // A slightly detuned twin of the fundamental gives the slow shimmer of a real bowl
            bowl.phases[0] += step * bowl.fundamental * 1.003
            sample += 0.5 * sin(bowl.phases[0]) * exp(-seconds / 14.0)
            for (p in BOWL_PARTIAL_RATIOS.indices) {
                bowl.phases[p + 1] += step * bowl.fundamental * BOWL_PARTIAL_RATIOS[p]
                sample += BOWL_PARTIAL_AMPS[p] * sin(bowl.phases[p + 1]) * exp(-seconds / BOWL_PARTIAL_DECAYS[p])
            }
            mixed += sample / 1.9 * bowl.gain * attack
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
        if (!next.bowlsEnabled) bowlStruck = false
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

    private fun noiseTarget(index: Int, activeIndex: Int): Double =
        if (!appliedSettings.muted && index == activeIndex && index != AmbientNoiseType.OFF.ordinal) {
            NOISE_GAIN * appliedSettings.noiseGain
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
        private const val PAD_GAIN = 0.60
        private const val NOISE_GAIN = 0.036
        // Per-texture makeup gains equalise perceived loudness across noise types
        private const val BROWN_MAKEUP = 4.5
        private const val PINK_MAKEUP = 1.9
        private const val WHITE_MAKEUP = 0.5
        private const val RAIN_MAKEUP = 1.2
        private const val OCEAN_MAKEUP = 2.9
        private const val WIND_MAKEUP = 2.5
        private const val WIND_DAMPING = 0.35
        private const val RAIN_DROPS_PER_SECOND = 22.0
        private const val MAX_DROPS = 10
        private const val MAX_BOWLS = 4
        private const val BOWL_SECONDS = 16.0
        private const val BOWL_MIN_GAP_SECONDS = 9.0
        private const val BOWL_GAP_SPREAD_SECONDS = 11.0
        private const val BOWL_GAIN = 0.06
        private val BOWL_NOTES = doubleArrayOf(110.0, 138.59, 164.81, 185.0, 220.0)
        private val BOWL_PARTIAL_RATIOS = doubleArrayOf(1.0, 2.76, 5.4)
        private val BOWL_PARTIAL_AMPS = doubleArrayOf(1.0, 0.45, 0.18)
        private val BOWL_PARTIAL_DECAYS = doubleArrayOf(14.0, 8.0, 4.0)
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
