package com.example

import com.example.audio.AmbientSynth
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot
import kotlin.random.Random

class AmbientSynthTest {

    private val sampleRate = 8000

    private fun render(synth: AmbientSynth, seconds: Int): ShortArray {
        val out = ShortArray(synth.sampleRate * seconds)
        var offset = 0
        val chunk = ShortArray(1024)
        while (offset < out.size) {
            synth.renderInto(chunk)
            val count = minOf(chunk.size, out.size - offset)
            System.arraycopy(chunk, 0, out, offset, count)
            offset += count
        }
        return out
    }

    private fun meanAbs(samples: ShortArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += abs(samples[i].toInt())
        return sum / (to - from)
    }

    /** Sign changes per sample: a cheap proxy for how high the dominant pitch sits. */
    private fun zeroCrossingRate(samples: ShortArray, from: Int, to: Int): Double {
        var crossings = 0
        for (i in from + 1 until to) {
            if ((samples[i] >= 0) != (samples[i - 1] >= 0)) crossings++
        }
        return crossings.toDouble() / (to - from)
    }

    @Test
    fun `fully disabled settings render pure silence`() {
        val synth = AmbientSynth(
            sampleRate = sampleRate,
            initialSettings = AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.OFF)
        )
        val samples = render(synth, 3)
        assertEquals(0.0, meanAbs(samples, 0, samples.size), 0.0)
    }

    @Test
    fun `pads alone produce an audible deep signal`() {
        val synth = AmbientSynth(
            sampleRate = sampleRate,
            initialSettings = AmbientSoundSettings(padsEnabled = true, noiseType = AmbientNoiseType.OFF)
        )
        val samples = render(synth, 8)
        val lastSecond = samples.size - sampleRate
        assertTrue("pads should be audible", meanAbs(samples, lastSecond, samples.size) > 100.0)
        // The entire default voicing, including upper chord tones, is lowered an octave.
        val zcr = zeroCrossingRate(samples, lastSecond, samples.size)
        assertTrue("pads should stay deep, got zcr=$zcr", zcr < 2.0 * 150.0 / sampleRate)
    }

    @Test
    fun `lower register settings lower the pad pitch`() {
        fun zcrFor(octave: Int): Double {
            val synth = AmbientSynth(
                sampleRate = sampleRate,
                initialSettings = AmbientSoundSettings(
                    padsEnabled = true,
                    noiseType = AmbientNoiseType.OFF,
                    octaveShift = octave
                )
            )
            val samples = render(synth, 8)
            return zeroCrossingRate(samples, samples.size - sampleRate, samples.size)
        }
        val high = zcrFor(1)
        val middle = zcrFor(0)
        val low = zcrFor(-1)
        assertTrue("middle ($middle) should sit below high ($high)", middle < high)
        assertTrue("low ($low) should sit below middle ($middle)", low < middle)
    }

    @Test
    fun `brown noise is much darker than white noise`() {
        fun zcrFor(noise: AmbientNoiseType): Double {
            val synth = AmbientSynth(
                sampleRate = sampleRate,
                initialSettings = AmbientSoundSettings(padsEnabled = false, noiseType = noise)
            )
            val samples = render(synth, 6)
            return zeroCrossingRate(samples, samples.size - sampleRate, samples.size)
        }
        val white = zcrFor(AmbientNoiseType.WHITE)
        val brown = zcrFor(AmbientNoiseType.BROWN)
        assertTrue("brown ($brown) should cross less than white ($white)", brown < white * 0.7)
    }

    @Test
    fun `both noises are deepened and follow octave setting`() {
        for (noise in listOf(AmbientNoiseType.WHITE, AmbientNoiseType.BROWN)) {
            fun crossings(octave: Int): Double {
                val synth = AmbientSynth(
                    sampleRate,
                    AmbientSoundSettings(padsEnabled = false, noiseType = noise, octaveShift = octave),
                    Random(42)
                )
                val samples = render(synth, 6)
                return zeroCrossingRate(samples, samples.size - sampleRate, samples.size)
            }
            val low = crossings(-1)
            val high = crossings(1)
            assertTrue("$noise should get deeper at lower octaves: $low vs $high", low < high)
            assertTrue("$noise should be softer than unfiltered white noise: $high", high < 0.5)
        }
    }

    @Test
    fun `noise octave shift retunes the noise layer on its own`() {
        for (noise in listOf(AmbientNoiseType.WHITE, AmbientNoiseType.BROWN)) {
            fun crossings(noiseOctave: Int): Double {
                val synth = AmbientSynth(
                    sampleRate,
                    AmbientSoundSettings(padsEnabled = false, noiseType = noise, noiseOctaveShift = noiseOctave),
                    Random(42)
                )
                val samples = render(synth, 6)
                return zeroCrossingRate(samples, samples.size - sampleRate, samples.size)
            }
            val low = crossings(-2)
            val high = crossings(2)
            assertTrue("$noise should deepen with its own octave: $low vs $high", low < high)
        }
    }

    @Test
    fun `noise volume scales the noise level and zero is silent`() {
        fun levelFor(volume: Float): Double {
            val synth = AmbientSynth(
                sampleRate,
                AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.BROWN, noiseVolume = volume),
                Random(42)
            )
            val samples = render(synth, 6)
            return meanAbs(samples, samples.size - sampleRate, samples.size)
        }
        val quiet = levelFor(0.5f)
        val loud = levelFor(2f)
        assertTrue("double volume ($loud) should clearly exceed half volume ($quiet)", loud > quiet * 2)
        assertEquals(0.0, levelFor(0f), 0.0)
    }

    @Test
    fun `pad volume scales the pad level and zero is silent`() {
        fun levelFor(volume: Float): Double {
            val synth = AmbientSynth(
                sampleRate,
                AmbientSoundSettings(padsEnabled = true, padVolume = volume, noiseType = AmbientNoiseType.OFF)
            )
            val samples = render(synth, 8)
            return meanAbs(samples, samples.size - sampleRate, samples.size)
        }
        val quiet = levelFor(0.5f)
        val loud = levelFor(2f)
        assertTrue("double volume ($loud) should clearly exceed half volume ($quiet)", loud > quiet * 2)
        assertEquals(0.0, levelFor(0f), 0.0)
    }

    @Test
    fun `noise volume does not change the pad level`() {
        fun padLevelBeneath(noiseVolume: Float): Double {
            val quiet = render(
                AmbientSynth(
                    sampleRate,
                    AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.BROWN, noiseVolume = noiseVolume),
                    Random(42)
                ),
                6
            )
            val withPads = render(
                AmbientSynth(
                    sampleRate,
                    AmbientSoundSettings(padsEnabled = true, noiseType = AmbientNoiseType.BROWN, noiseVolume = noiseVolume),
                    Random(42)
                ),
                6
            )
            val difference = ShortArray(sampleRate) { i ->
                (withPads[withPads.size - sampleRate + i] - quiet[quiet.size - sampleRate + i]).toShort()
            }
            return meanAbs(difference, 0, difference.size)
        }
        val padsUnderSoftNoise = padLevelBeneath(0.25f)
        val padsUnderLoudNoise = padLevelBeneath(2f)
        assertTrue(
            "pads ($padsUnderLoudNoise) should stay close to their soft-noise level ($padsUnderSoftNoise)",
            padsUnderLoudNoise > padsUnderSoftNoise * 0.8
        )
    }

    @Test
    fun `pads remain audible beneath each noise layer`() {
        for (noise in listOf(AmbientNoiseType.WHITE, AmbientNoiseType.BROWN)) {
            val withPads = render(AmbientSynth(sampleRate, AmbientSoundSettings(noiseType = noise), Random(42)), 6)
            val withoutPads = render(
                AmbientSynth(sampleRate, AmbientSoundSettings(padsEnabled = false, noiseType = noise), Random(42)), 6
            )
            val difference = ShortArray(sampleRate) { i ->
                (withPads[withPads.size - sampleRate + i] - withoutPads[withoutPads.size - sampleRate + i]).toShort()
            }
            assertTrue("$noise should include audible pads", meanAbs(difference, 0, difference.size) > 400)
        }
    }

    @Test
    fun `live settings update fades the soundscape out`() {
        val synth = AmbientSynth(
            sampleRate = sampleRate,
            initialSettings = AmbientSoundSettings(padsEnabled = true, noiseType = AmbientNoiseType.BROWN)
        )
        val playing = render(synth, 6)
        val playingLevel = meanAbs(playing, playing.size - sampleRate, playing.size)
        assertTrue(playingLevel > 100.0)

        synth.updateSettings(AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.OFF))
        val fading = render(synth, 10)
        val fadedLevel = meanAbs(fading, fading.size - sampleRate, fading.size)
        assertTrue(
            "should fade to near silence (was $playingLevel, now $fadedLevel)",
            fadedLevel < playingLevel * 0.05
        )
    }

    @Test
    fun `live octave changes retune pads and mute can be reversed`() {
        val settings = AmbientSoundSettings(noiseType = AmbientNoiseType.OFF, octaveShift = 1)
        val synth = AmbientSynth(sampleRate, settings)
        val high = render(synth, 8)
        synth.updateSettings(settings.copy(octaveShift = -1))
        val low = render(synth, 10)
        assertTrue(
            zeroCrossingRate(low, low.size - sampleRate, low.size) <
                zeroCrossingRate(high, high.size - sampleRate, high.size)
        )
        synth.updateSettings(settings.copy(muted = true))
        val muted = render(synth, 8)
        assertTrue(meanAbs(muted, muted.size - sampleRate, muted.size) < 5)
        synth.updateSettings(settings)
        val unmuted = render(synth, 5)
        assertTrue(meanAbs(unmuted, unmuted.size - sampleRate, unmuted.size) > 100)
    }

    @Test
    fun `background pads continue through multiple chord changes without touches`() {
        val synth = AmbientSynth(sampleRate, AmbientSoundSettings(noiseType = AmbientNoiseType.OFF))
        val samples = render(synth, 95)
        for (second in 1 until 95) {
            assertTrue(
                "background chord should remain audible at second $second",
                meanAbs(samples, second * sampleRate, (second + 1) * sampleRate) > 200
            )
        }
    }

    @Test
    fun `touch chords contain multiple notes and sustain over ten seconds with overlapping pads`() {
        val settings = AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.OFF)
        val synth = AmbientSynth(sampleRate, settings)
        synth.playMeditationPad(0f, 0.5f, 0.5f)
        val first = render(synth, 3)
        fun magnitude(samples: ShortArray, frequency: Double): Double {
            var real = 0.0
            var imaginary = 0.0
            for (i in samples.size - sampleRate until samples.size) {
                val phase = 2 * PI * frequency * i / sampleRate
                real += samples[i] * cos(phase)
                imaginary += samples[i] * sin(phase)
            }
            return 2 * hypot(real, imaginary) / sampleRate
        }
        for (frequency in listOf(55.0, 69.295, 82.405)) {
            assertTrue("touch chord should include $frequency Hz", magnitude(first, frequency) > 300)
        }
        synth.playMeditationPad(0.3f, 0.5f, 0.5f)
        val overlap = render(synth, 8)
        assertTrue("first pad should sustain at eleven seconds", magnitude(overlap, 55.0) > 150)
        assertTrue("second pad should overlap first", magnitude(overlap, 61.735) > 300)
        val tail = render(synth, 8)
        assertEquals(0.0, meanAbs(tail, tail.size - sampleRate, tail.size), 0.0)
    }

    @Test
    fun `touch pads follow live octave settings and mute clears their tails`() {
        val settings = AmbientSoundSettings(padsEnabled = false, noiseType = AmbientNoiseType.OFF)
        val synth = AmbientSynth(sampleRate, settings)
        synth.playMeditationPad(0f, 0.5f, 0.5f)
        val low = render(synth, 3)
        assertTrue(meanAbs(low, low.size - sampleRate, low.size) > 300)
        synth.updateSettings(settings.copy(octaveShift = 1))
        val high = render(synth, 3)
        assertTrue(
            zeroCrossingRate(high, high.size - sampleRate, high.size) >
                zeroCrossingRate(low, low.size - sampleRate, low.size) * 1.5
        )
        synth.updateSettings(settings.copy(muted = true))
        val muted = render(synth, 1)
        assertEquals(0.0, meanAbs(muted, 0, muted.size), 0.0)
    }

    @Test
    fun `every nature noise type is audible and finite while off is silent`() {
        for (type in AmbientNoiseType.entries) {
            val synth = AmbientSynth(
                sampleRate = sampleRate,
                initialSettings = AmbientSoundSettings(padsEnabled = false, noiseType = type)
            )
            val samples = render(synth, 12)
            val level = meanAbs(samples, samples.size - 4 * sampleRate, samples.size)
            if (type == AmbientNoiseType.OFF) {
                assertEquals("$type", 0.0, level, 0.0)
            } else {
                assertTrue("$type should be audible, got $level", level > 50.0)
                assertTrue("$type should not clip", samples.all { abs(it.toInt()) < 20000 })
            }
        }
    }

    @Test
    fun `singing bowls strike on their own and stop when muted`() {
        val settings = AmbientSoundSettings(
            padsEnabled = false,
            noiseType = AmbientNoiseType.OFF,
            bowlsEnabled = true
        )
        val synth = AmbientSynth(sampleRate, settings)
        val rung = render(synth, 6)
        assertTrue("a bowl should ring shortly after enabling", meanAbs(rung, 3 * sampleRate, rung.size) > 100.0)
        synth.updateSettings(settings.copy(muted = true))
        val muted = render(synth, 1)
        assertEquals(0.0, meanAbs(muted, 0, muted.size), 0.0)
    }
}
