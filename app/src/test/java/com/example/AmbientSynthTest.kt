package com.example

import com.example.audio.AmbientSynth
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientPadRegister
import com.example.data.local.AmbientSoundSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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
        // Deep pads at the default DEEP register never pitch above the bass range
        val zcr = zeroCrossingRate(samples, lastSecond, samples.size)
        assertTrue("pads should stay deep, got zcr=$zcr", zcr < 2.0 * 300.0 / sampleRate)
    }

    @Test
    fun `lower register settings lower the pad pitch`() {
        fun zcrFor(register: AmbientPadRegister): Double {
            val synth = AmbientSynth(
                sampleRate = sampleRate,
                initialSettings = AmbientSoundSettings(
                    padsEnabled = true,
                    noiseType = AmbientNoiseType.OFF,
                    padRegister = register
                )
            )
            val samples = render(synth, 8)
            return zeroCrossingRate(samples, samples.size - sampleRate, samples.size)
        }
        val low = zcrFor(AmbientPadRegister.LOW)
        val deep = zcrFor(AmbientPadRegister.DEEP)
        val deepest = zcrFor(AmbientPadRegister.DEEPEST)
        assertTrue("DEEP ($deep) should sit below LOW ($low)", deep < low)
        assertTrue("DEEPEST ($deepest) should sit below DEEP ($deep)", deepest < deep)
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
        assertTrue("brown ($brown) should cross far less than white ($white)", brown < white / 4.0)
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
}
