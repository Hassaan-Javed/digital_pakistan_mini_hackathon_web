package com.hxh.besafe.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.hxh.besafe.R
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.util.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AlertSoundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarm()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val levelCode = intent?.getIntExtra(EXTRA_LEVEL, 1) ?: 1
                val level = IncidentLevel.fromCode(levelCode) ?: IncidentLevel.WARNING
                val victimName = intent?.getStringExtra(EXTRA_VICTIM_NAME) ?: "SafeHands alert"
                val maxDurationMs = intent?.getLongExtra(EXTRA_DURATION_MS, DEFAULT_MAX_DURATION_MS)
                    ?: DEFAULT_MAX_DURATION_MS
                startForegroundCompat(level, victimName)
                playAlarm(level, maxDurationMs)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(level: IncidentLevel, victimName: String) {
        val silencePi = PendingIntent.getService(
            this, 5001,
            Intent(this, AlertSoundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, NotificationChannels.ALERT_PLAYBACK)
            .setSmallIcon(R.drawable.ic_notifications_active)
            .setContentTitle("${level.shortLabel}: $victimName")
            .setContentText("Playing ${level.shortLabel.lowercase()} alarm sound")
            .setOngoing(true)
            .setSilent(true)
            .addAction(R.drawable.ic_volume_off, "Silence", silencePi)
            .build()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun playAlarm(level: IncidentLevel, maxDurationMs: Long) {
        stopMediaOnly()
        val rawRes = when (level) {
            IncidentLevel.WARNING -> R.raw.alert_warning
            IncidentLevel.DANGER -> R.raw.alert_danger
            IncidentLevel.CATASTROPHE -> R.raw.alert_catastrophe
        }

        val am = getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .build()
            .also { am?.requestAudioFocus(it) }

        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "safehands:alert_alarm")?.apply {
            acquire(maxDurationMs + 5_000L)
        }

        val afd = resources.openRawResourceFd(rawRes) ?: return
        mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(attrs)
            setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            isLooping = true
            prepare()
            start()
        }

        stopJob?.cancel()
        stopJob = serviceScope.launch {
            delay(maxDurationMs)
            stopAlarm()
            stopSelf()
        }
    }

    private fun stopMediaOnly() {
        stopJob?.cancel()
        stopJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        audioFocusRequest?.let { req ->
            getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(req)
        }
        audioFocusRequest = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun stopAlarm() {
        stopMediaOnly()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopMediaOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.hxh.besafe.ALERT_SOUND_START"
        const val ACTION_STOP = "com.hxh.besafe.ALERT_SOUND_STOP"
        const val EXTRA_LEVEL = "extra_level"
        const val EXTRA_VICTIM_NAME = "extra_victim_name"
        const val EXTRA_DURATION_MS = "extra_duration_ms"
        private const val DEFAULT_MAX_DURATION_MS = 120_000L
        private const val NOTIFICATION_ID = 4201

        fun play(context: Context, level: IncidentLevel, victimName: String, durationMs: Long = DEFAULT_MAX_DURATION_MS) {
            val intent = Intent(context, AlertSoundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LEVEL, level.code)
                putExtra(EXTRA_VICTIM_NAME, victimName)
                putExtra(EXTRA_DURATION_MS, durationMs)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AlertSoundService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
