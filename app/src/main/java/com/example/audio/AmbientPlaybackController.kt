package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.local.AmbientSoundSettings

internal class AmbientPlaybackController(
    private val context: Context,
    private val lifecycle: Lifecycle,
    initialSettings: AmbientSoundSettings,
    private val allowBackgroundPlayback: Boolean,
    private val silenceTouchSounds: () -> Unit,
    private val syncSoundscape: (AmbientSoundSettings?) -> Unit = { AmbientSoundService.sync(context, it) }
) {
    private var settings: AmbientSoundSettings = initialSettings
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val observer = LifecycleEventObserver { _, _ -> syncPlayback() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            syncPlayback(screenOff = intent.action == Intent.ACTION_SCREEN_OFF)
        }
    }

    fun start() {
        lifecycle.addObserver(observer)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
        syncPlayback()
    }

    /** Retunes the running soundscape in place so dragging a slider never restarts the service. */
    fun updateSettings(newSettings: AmbientSoundSettings) {
        if (newSettings == settings) return
        settings = newSettings
        syncPlayback()
    }

    fun stop() {
        lifecycle.removeObserver(observer)
        context.unregisterReceiver(receiver)
        silenceTouchSounds()
        if (!allowBackgroundPlayback) syncSoundscape(null)
    }

    private fun syncPlayback(screenOff: Boolean = false) {
        val homeVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            powerManager.isInteractive && !screenOff
        val activeSettings = settings.takeIf { it.isAudible && (allowBackgroundPlayback || homeVisible) }
        syncSoundscape(activeSettings)
        if (!homeVisible || allowBackgroundPlayback || settings.muted) silenceTouchSounds()
    }
}