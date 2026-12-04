package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientPadRegister
import com.example.data.local.AmbientSoundSettings
import com.example.data.local.CalmSoundPrefs
import com.example.data.local.SessionPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalmSoundPrefsTest {

    @Test
    fun `calm sound prefs round trip per mode and stop action silences home`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SessionPreferences(context)

        val custom = CalmSoundPrefs(
            home = AmbientSoundSettings(
                padsEnabled = false,
                noiseType = AmbientNoiseType.WHITE,
                padRegister = AmbientPadRegister.DEEPEST
            ),
            meditation = AmbientSoundSettings(
                padsEnabled = true,
                noiseType = AmbientNoiseType.OFF,
                padRegister = AmbientPadRegister.LOW
            )
        )
        prefs.setCalmSoundPrefs(custom)
        assertEquals(custom, prefs.calmSoundPrefsFlow.first())
        // Home still audible through noise alone; meditation audible through pads alone
        assertTrue(custom.home.isAudible)
        assertTrue(custom.meditation.isAudible)

        prefs.disableHomeAmbience()
        val silenced = prefs.calmSoundPrefsFlow.first()
        assertFalse(silenced.home.padsEnabled)
        assertEquals(AmbientNoiseType.OFF, silenced.home.noiseType)
        assertFalse(silenced.home.isAudible)
        // Meditation settings are untouched by the home stop action
        assertEquals(custom.meditation, silenced.meditation)
    }
}
