package com.example

import android.app.Application
import android.media.AudioTrack
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AmbientSoundService
import com.example.audio.AmbientSynth
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import com.example.ui.CalmSoundEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioTrack
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [AmbientSoundServiceTest.RecordingAudioTrack::class])
class AmbientSoundServiceTest {
    class Capture(val targetFrames: Int, val writeLimit: Int = Int.MAX_VALUE) {
        val samples = ShortArray(targetFrames)
        val ready = CountDownLatch(1)
        var frames = 0

        @Synchronized
        fun write(data: ShortArray, offset: Int, count: Int): Int {
            val accepted = minOf(count, writeLimit)
            val copied = minOf(accepted, targetFrames - frames)
            data.copyInto(samples, frames, offset, offset + copied)
            frames += copied
            if (frames == targetFrames) ready.countDown()
            return accepted
        }
    }

    @Implements(AudioTrack::class)
    class RecordingAudioTrack : ShadowAudioTrack() {
        private val capture = nextCapture

        @Implementation
        fun write(data: ShortArray, offset: Int, count: Int): Int {
            return capture.write(data, offset, count)
        }

        companion object {
            lateinit var nextCapture: Capture
        }
    }

    private fun captureServiceOutput(touch: Boolean, writeLimit: Int = Int.MAX_VALUE): ShortArray {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = AmbientSoundSettings(padsEnabled = !touch, noiseType = AmbientNoiseType.OFF)
        val capture = Capture(AmbientSynth.DEFAULT_SAMPLE_RATE * 4, writeLimit)
        RecordingAudioTrack.nextCapture = capture
        if (touch) {
            AmbientSoundService.playMeditationPad(app, settings, 0f, 0.5f, 0.5f)
        } else {
            AmbientSoundService.sync(app, settings)
        }
        val intent = shadowOf(app).nextStartedService
        val controller = Robolectric.buildService(AmbientSoundService::class.java, intent).create()
        try {
            controller.startCommand(0, 1)
            assertTrue("service must send PCM to AudioTrack", capture.ready.await(10, TimeUnit.SECONDS))
            return capture.samples
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `meditation service sends audible background chords to the audio output without touching`() {
        val samples = captureServiceOutput(touch = false)
        val lastSecond = samples.takeLast(AmbientSynth.DEFAULT_SAMPLE_RATE)
        assertTrue("background output must not be silent", lastSecond.map { abs(it.toInt()) }.average() > 400)
    }

    @Test
    fun `meditation touch sends an audible bass chord to the audio output without a background bed`() {
        val samples = captureServiceOutput(touch = true)
        val lastSecond = samples.takeLast(AmbientSynth.DEFAULT_SAMPLE_RATE)
        assertTrue("touch output must not be silent", lastSecond.map { abs(it.toInt()) }.average() > 400)
    }

    @Test
    fun `partial audio-track writes preserve every frame of the background chords`() {
        val samples = captureServiceOutput(touch = false, writeLimit = 137)
        val expected = ShortArray(samples.size)
        AmbientSynth(initialSettings = AmbientSoundSettings(noiseType = AmbientNoiseType.OFF)).renderInto(expected)
        assertArrayEquals(expected, samples)
    }

    @Test
    fun `home touch tones are played in a low register and follow octave controls`() {
        fun captureTone(multiplier: Float): ShortArray {
            val capture = Capture((CalmSoundEngine.SAMPLE_RATE * 1.4f).toInt())
            RecordingAudioTrack.nextCapture = capture
            val engine = CalmSoundEngine()
            engine.homeFrequencyMultiplier = multiplier
            try {
                engine.onGentleTouch()
                assertTrue("home tone must reach AudioTrack", capture.ready.await(10, TimeUnit.SECONDS))
                return capture.samples
            } finally {
                engine.release()
            }
        }
        fun dominantPitch(samples: ShortArray): Double {
            var crossings = 0
            for (i in 1 until samples.size) {
                if (samples[i - 1] < 0 && samples[i] >= 0) crossings++
            }
            return crossings / 1.4
        }
        val pitch = dominantPitch(captureTone(AmbientSoundSettings().tonalFrequencyMultiplier))
        assertTrue("home touch should be 110-370 Hz, was $pitch", pitch in 105.0..375.0)
        val lowered = dominantPitch(captureTone(AmbientSoundSettings(octaveShift = -2).tonalFrequencyMultiplier))
        assertTrue("lowering two octaves should move all home notes below 100 Hz", lowered < 100)
    }
}
