package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.MainActivity
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientSoundSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground media-playback service that streams the procedurally generated deep
 * ambient soundscape ([AmbientSynth]) so pads and noise keep playing with the screen
 * off — Nepho doubles as a sleep sound machine. The UI keeps it in sync via [sync];
 * the ongoing notification opens the app, where sound can be muted.
 */
class AmbientSoundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var synth: AmbientSynth? = null
    private var playbackJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var currentSettings = AmbientSoundSettings()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_PLAY_PAD -> {
                val settings = AmbientSoundSettings(
                    padsEnabled = intent.getBooleanExtra(EXTRA_PADS_ENABLED, true),
                    padVolume = intent.getFloatExtra(EXTRA_PAD_VOLUME, 1f).coerceIn(0f, 2f),
                    noiseType = parseEnum(intent.getStringExtra(EXTRA_NOISE_TYPE), AmbientNoiseType.BROWN),
                    octaveShift = intent.getIntExtra(EXTRA_OCTAVE_SHIFT, 0).coerceIn(-2, 2),
                    noiseOctaveShift = intent.getIntExtra(EXTRA_NOISE_OCTAVE_SHIFT, 0).coerceIn(-2, 2),
                    noiseVolume = intent.getFloatExtra(EXTRA_NOISE_VOLUME, 1f).coerceIn(0f, 2f),
                    padOctaveShift = intent.getIntExtra(EXTRA_PAD_OCTAVE_SHIFT, 0).coerceIn(-2, 2),
                    touchOctaveShift = intent.getIntExtra(EXTRA_TOUCH_OCTAVE_SHIFT, 0).coerceIn(-2, 2),
                    touchVolume = intent.getFloatExtra(EXTRA_TOUCH_VOLUME, 1f).coerceIn(0f, 2f),
                    bowlsEnabled = intent.getBooleanExtra(EXTRA_BOWLS_ENABLED, false),
                    bowlVolume = intent.getFloatExtra(EXTRA_BOWL_VOLUME, 1f).coerceIn(0f, 2f)
                )
                startInForeground()
                ensurePlaying(settings)
                if (intent.action == ACTION_PLAY_PAD) {
                    synth?.playMeditationPad(
                        intent.getFloatExtra(EXTRA_X, 0.5f),
                        intent.getFloatExtra(EXTRA_Y, 0.5f),
                        intent.getFloatExtra(EXTRA_INTENSITY, 0.25f)
                    )
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        playbackJob?.cancel()
        playbackJob = null
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensurePlaying(settings: AmbientSoundSettings) {
        currentSettings = settings
        if (playbackJob?.isActive == true) {
            synth?.let {
                it.updateSettings(settings)
                return
            }
        }
        val newSynth = AmbientSynth(initialSettings = settings)
        synth = newSynth
        acquireWakeLock()
        playbackJob = scope.launch {
            val track = buildStreamingTrack(newSynth.sampleRate) ?: run {
                stopSelf()
                return@launch
            }
            val buffer = ShortArray(BUFFER_FRAMES)
            var silentFrames = 0
            try {
                track.play()
                while (isActive) {
                    newSynth.renderInto(buffer)
                    // Blocking write paces the render loop to real time
                    var offset = 0
                    while (offset < buffer.size && isActive) {
                        val written = track.write(buffer, offset, buffer.size - offset)
                        check(written > 0) { "Ambient audio write failed: $written" }
                        offset += written
                    }
                    silentFrames = if (!newSynth.hasTouchPads && !currentSettings.isAudible) {
                        silentFrames + buffer.size
                    } else {
                        0
                    }
                    if (silentFrames >= newSynth.sampleRate * 2) {
                        stopSelf()
                        break
                    }
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                reportPlaybackFailure(this@AmbientSoundService, error)
                stopSelf()
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun buildStreamingTrack(sampleRate: Int): AudioTrack? {
        return runCatching {
            val minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(minBuffer, BUFFER_FRAMES * 4))
                .build()
        }.onFailure { reportPlaybackFailure(this, it) }.getOrNull()
    }

    internal fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.ambient_sound_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }
        val openIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nepho_notification)
            .setContentTitle(getString(R.string.ambient_sound_notification_title))
            .setContentText(getString(R.string.ambient_sound_notification_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock != null) return
        wakeLock = runCatching {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.release() }
        wakeLock = null
    }

    companion object {
        private const val ACTION_START = "com.example.audio.action.START_AMBIENCE"
        private const val ACTION_PLAY_PAD = "com.example.audio.action.PLAY_PAD"
        private const val EXTRA_X = "extra_x"
        private const val EXTRA_Y = "extra_y"
        private const val EXTRA_INTENSITY = "extra_intensity"
        private const val EXTRA_PADS_ENABLED = "extra_pads_enabled"
        private const val EXTRA_PAD_VOLUME = "extra_pad_volume"
        private const val EXTRA_NOISE_TYPE = "extra_noise_type"
        private const val EXTRA_OCTAVE_SHIFT = "extra_octave_shift"
        private const val EXTRA_NOISE_OCTAVE_SHIFT = "extra_noise_octave_shift"
        private const val EXTRA_NOISE_VOLUME = "extra_noise_volume"
        private const val EXTRA_PAD_OCTAVE_SHIFT = "extra_pad_octave_shift"
        private const val EXTRA_TOUCH_OCTAVE_SHIFT = "extra_touch_octave_shift"
        private const val EXTRA_TOUCH_VOLUME = "extra_touch_volume"
        private const val EXTRA_BOWLS_ENABLED = "extra_bowls_enabled"
        private const val EXTRA_BOWL_VOLUME = "extra_bowl_volume"
        private const val TAG = "AmbientSoundService"
        private const val CHANNEL_ID = "nepho_ambient_sound"
        private const val NOTIFICATION_ID = 0x50AD
        private const val BUFFER_FRAMES = 2048
        private const val WAKE_LOCK_TAG = "nepho:ambient_sound"

        private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
            if (raw.isNullOrBlank()) return fallback
            return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
        }

        /**
         * Brings the service in line with [settings]: starts or retunes the soundscape
         * when audible, stops it entirely when null or silent.
         */
        fun sync(context: Context, settings: AmbientSoundSettings?) {
            if (settings == null || !settings.isAudible) {
                context.stopService(Intent(context, AmbientSoundService::class.java))
                return
            }
            startIntent(context, settingsIntent(context, settings, ACTION_START))
        }

        fun playMeditationPad(
            context: Context,
            settings: AmbientSoundSettings,
            xFraction: Float,
            yFraction: Float,
            intensity: Float
        ) {
            if (settings.muted) return
            val intent = settingsIntent(context, settings, ACTION_PLAY_PAD)
                .putExtra(EXTRA_X, xFraction)
                .putExtra(EXTRA_Y, yFraction)
                .putExtra(EXTRA_INTENSITY, intensity)
            startIntent(context, intent)
        }

        private fun settingsIntent(context: Context, settings: AmbientSoundSettings, action: String): Intent =
            Intent(context, AmbientSoundService::class.java)
                .setAction(action)
                .putExtra(EXTRA_PADS_ENABLED, settings.padsEnabled)
                .putExtra(EXTRA_PAD_VOLUME, settings.padVolume.coerceIn(0f, 2f))
                .putExtra(EXTRA_NOISE_TYPE, settings.noiseType.name)
                .putExtra(EXTRA_OCTAVE_SHIFT, settings.octaveShift.coerceIn(-2, 2))
                .putExtra(EXTRA_NOISE_OCTAVE_SHIFT, settings.noiseOctaveShift.coerceIn(-2, 2))
                .putExtra(EXTRA_NOISE_VOLUME, settings.noiseVolume.coerceIn(0f, 2f))
                .putExtra(EXTRA_PAD_OCTAVE_SHIFT, settings.padOctaveShift.coerceIn(-2, 2))
                .putExtra(EXTRA_TOUCH_OCTAVE_SHIFT, settings.touchOctaveShift.coerceIn(-2, 2))
                .putExtra(EXTRA_TOUCH_VOLUME, settings.touchVolume.coerceIn(0f, 2f))
                .putExtra(EXTRA_BOWLS_ENABLED, settings.bowlsEnabled)
                .putExtra(EXTRA_BOWL_VOLUME, settings.bowlVolume.coerceIn(0f, 2f))

        private fun startIntent(context: Context, intent: Intent) {
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { reportPlaybackFailure(context, it) }
        }

        private fun reportPlaybackFailure(context: Context, error: Throwable) {
            Log.e(TAG, "Unable to play ambient audio", error)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context.applicationContext, R.string.ambient_sound_playback_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
