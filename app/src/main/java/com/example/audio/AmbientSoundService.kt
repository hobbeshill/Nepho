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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.AmbientNoiseType
import com.example.data.local.AmbientPadRegister
import com.example.data.local.AmbientSoundSettings
import com.example.data.local.SessionPreferences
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
 * the ongoing notification exposes a stop action that also silences the home
 * soundscape preference.
 */
class AmbientSoundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var synth: AmbientSynth? = null
    private var playbackJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val appContext = applicationContext
                // Independent scope: the write must survive this service being destroyed
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { SessionPreferences(appContext).disableHomeAmbience() }
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val settings = AmbientSoundSettings(
                    padsEnabled = intent.getBooleanExtra(EXTRA_PADS_ENABLED, true),
                    noiseType = parseEnum(intent.getStringExtra(EXTRA_NOISE_TYPE), AmbientNoiseType.BROWN),
                    padRegister = parseEnum(intent.getStringExtra(EXTRA_PAD_REGISTER), AmbientPadRegister.DEEP)
                )
                startInForeground()
                ensurePlaying(settings)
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
        synth?.let {
            it.updateSettings(settings)
            return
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
            try {
                runCatching { track.play() }
                while (isActive) {
                    newSynth.renderInto(buffer)
                    // Blocking write paces the render loop to real time
                    val written = track.write(buffer, 0, buffer.size)
                    if (written < 0) break
                }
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
        }.getOrNull()
    }

    private fun buildNotification(): Notification {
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
        val stopIntent = Intent(this, AmbientSoundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nepho_notification)
            .setContentTitle(getString(R.string.ambient_sound_notification_title))
            .setContentText(getString(R.string.ambient_sound_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.ambient_sound_stop), stopPending)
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
        private const val ACTION_STOP = "com.example.audio.action.STOP_AMBIENCE"
        private const val EXTRA_PADS_ENABLED = "extra_pads_enabled"
        private const val EXTRA_NOISE_TYPE = "extra_noise_type"
        private const val EXTRA_PAD_REGISTER = "extra_pad_register"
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
            val intent = Intent(context, AmbientSoundService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_PADS_ENABLED, settings.padsEnabled)
                .putExtra(EXTRA_NOISE_TYPE, settings.noiseType.name)
                .putExtra(EXTRA_PAD_REGISTER, settings.padRegister.name)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
