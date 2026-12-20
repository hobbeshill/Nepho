package com.example

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import com.example.data.local.CalmSoundPrefs
import com.example.data.local.CalmVisualPrefs
import com.example.data.local.HomeSectionPrefs
import com.example.data.local.SessionPreferences
import com.example.audio.AmbientSoundService
import com.example.audio.AmbientPlaybackController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import android.app.Application
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalmSoundPrefsTest {

    private class PlaybackFixture(meditation: Boolean = false, muted: Boolean = false) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = AmbientSoundSettings(muted = muted)
        val requests = mutableListOf<AmbientSoundSettings?>()
        var silenced = false
        val powerManager = shadowOf(context.getSystemService(Context.POWER_SERVICE) as PowerManager)
        val controller = AmbientPlaybackController(
            context, lifecycle, settings, meditation,
            silenceTouchSounds = { silenced = true },
            syncSoundscape = { requests.add(it) }
        )

        init {
            powerManager.setIsInteractive(true)
            lifecycle.currentState = Lifecycle.State.RESUMED
            controller.start()
        }

        fun screenOff() {
            powerManager.setIsInteractive(false)
            context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `home ambience stops on pause and resumes only when home is visible`() {
        val fixture = PlaybackFixture()
        try {
            assertEquals(fixture.settings, fixture.requests.last())
            fixture.lifecycle.currentState = Lifecycle.State.STARTED
            assertEquals(null, fixture.requests.last())
            assertTrue(fixture.silenced)
            fixture.lifecycle.currentState = Lifecycle.State.RESUMED
            assertEquals(fixture.settings, fixture.requests.last())
        } finally {
            fixture.controller.stop()
        }
        assertEquals(null, fixture.requests.last())
    }

    @Test
    fun `home ambience stops immediately when screen turns off even if activity is resumed`() {
        val fixture = PlaybackFixture()
        try {
            fixture.screenOff()
            assertEquals(null, fixture.requests.last())
            assertTrue(fixture.silenced)
            fixture.lifecycle.currentState = Lifecycle.State.STARTED
            fixture.powerManager.setIsInteractive(true)
            fixture.context.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(null, fixture.requests.last())
            fixture.lifecycle.currentState = Lifecycle.State.RESUMED
            assertEquals(fixture.settings, fixture.requests.last())
        } finally {
            fixture.controller.stop()
        }
    }

    @Test
    fun `muted home never plays on resume or screen wake`() {
        val fixture = PlaybackFixture(muted = true)
        try {
            fixture.screenOff()
            fixture.lifecycle.currentState = Lifecycle.State.STARTED
            fixture.powerManager.setIsInteractive(true)
            fixture.lifecycle.currentState = Lifecycle.State.RESUMED
            assertTrue(fixture.requests.all { it == null })
            assertTrue(fixture.silenced)
        } finally {
            fixture.controller.stop()
        }
    }

    @Test
    fun `meditation ambience survives screen off background and composition disposal`() {
        val fixture = PlaybackFixture(meditation = true)
        try {
            fixture.screenOff()
            fixture.lifecycle.currentState = Lifecycle.State.CREATED
            assertTrue(fixture.requests.all { it == fixture.settings })
        } finally {
            fixture.controller.stop()
        }
        assertEquals(fixture.settings, fixture.requests.last())
    }

    @Test
    fun `meditation bed and touches start the same service with selected sound settings`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = shadowOf(context)
        val settings = AmbientSoundSettings(octaveShift = 1, noiseOctaveShift = -1, noiseVolume = 1.5f, padVolume = 0.5f)
        AmbientSoundService.sync(context, settings)
        val bedIntent = application.nextStartedService
        assertNotNull(bedIntent)
        assertTrue(bedIntent.getBooleanExtra("extra_pads_enabled", false))
        assertEquals(0.5f, bedIntent.getFloatExtra("extra_pad_volume", 1f), 0.001f)
        assertEquals(1, bedIntent.getIntExtra("extra_octave_shift", 0))
        assertEquals(-1, bedIntent.getIntExtra("extra_noise_octave_shift", 0))
        assertEquals(1.5f, bedIntent.getFloatExtra("extra_noise_volume", 1f), 0.001f)

        AmbientSoundService.playMeditationPad(context, settings, 0.3f, 0.7f, 0.5f)
        val touchIntent = application.nextStartedService
        assertEquals(bedIntent.component, touchIntent.component)
        assertEquals("com.example.audio.action.PLAY_PAD", touchIntent.action)
        assertTrue(touchIntent.getBooleanExtra("extra_pads_enabled", false))
        assertEquals(1, touchIntent.getIntExtra("extra_octave_shift", 0))
        assertEquals(0.3f, touchIntent.getFloatExtra("extra_x", 0f), 0.001f)

        AmbientSoundService.playMeditationPad(context, settings.copy(muted = true), 0.3f, 0.7f, 0.5f)
        assertEquals(null, application.nextStartedService)
    }

    @Test
    fun `background notification opens app without playback controls`() {
        val controller = Robolectric.buildService(AmbientSoundService::class.java).create()
        try {
            val notification = controller.get().buildNotification()
            assertTrue(notification.actions.isNullOrEmpty())
            assertNotNull(notification.contentIntent)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `calm sound prefs round trip mute and octave per mode`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SessionPreferences(context)

        val custom = CalmSoundPrefs(
            home = AmbientSoundSettings(
                padsEnabled = false,
                noiseType = AmbientNoiseType.PINK,
                octaveShift = -2,
                noiseOctaveShift = 2,
                noiseVolume = 0.25f,
                muted = true
            ),
            meditation = AmbientSoundSettings(
                padsEnabled = true,
                padVolume = 0.75f,
                noiseType = AmbientNoiseType.OFF,
                octaveShift = 1,
                noiseOctaveShift = -1,
                noiseVolume = 1.75f
            )
        )
        prefs.setCalmSoundPrefs(custom)
        assertEquals(custom, prefs.calmSoundPrefsFlow.first())
        assertFalse(custom.home.isAudible)
        assertTrue(custom.meditation.isAudible)

        prefs.setCalmSoundPrefs(custom.copy(home = custom.home.copy(muted = false)))
        val unmuted = prefs.calmSoundPrefsFlow.first()
        assertTrue(unmuted.home.isAudible)
        assertEquals(AmbientNoiseType.PINK, unmuted.home.noiseType)
        assertEquals(custom.meditation, unmuted.meditation)
    }

    @Test
    fun `quote visibility and custom accent color preferences round trip`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SessionPreferences(context)
        val sections = HomeSectionPrefs(showQuotes = false)
        val visuals = CalmVisualPrefs(
            accentRed = 0.1f,
            accentGreen = 0.4f,
            accentBlue = 0.9f,
            customAccentEnabled = true
        )

        prefs.setHomeSections(sections)
        prefs.setCalmVisualPrefs(visuals)

        assertEquals(false, prefs.homeSectionsFlow.first().showQuotes)
        val restored = prefs.calmVisualPrefsFlow.first()
        assertEquals(0.1f, restored.accentRed, 0.001f)
        assertEquals(0.4f, restored.accentGreen, 0.001f)
        assertEquals(0.9f, restored.accentBlue, 0.001f)
        assertTrue(restored.customAccentEnabled)
    }
}
