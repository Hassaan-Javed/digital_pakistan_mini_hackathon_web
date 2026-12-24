package com.hxh.besafe.engine

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.hxh.besafe.R
import com.hxh.besafe.service.ProtectionService
import com.hxh.besafe.ui.call.FakeCallActivity
import com.hxh.besafe.util.NotificationChannels
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class FakeCallManager(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var scheduledJob: Job? = null
    private var ringtonePlayer: MediaPlayer? = null
    private var autoStopJob: Job? = null

    fun schedule(callerName: String, delayMs: Long = 5_000L) {
        cancel()
        android.util.Log.i("FakeCallManager", "Scheduled fake call from '$callerName' in ${delayMs}ms")
        scheduledJob = scope.launch {
            delay(delayMs)
            showIncomingCall(callerName)
        }
    }

    fun showIncomingCall(callerName: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val displayName = callerName.ifBlank { "Mom" }

        // Wake the screen if locked/asleep so full-screen intent pops immediately.
        wakeScreenBriefly()

        // Play looping ringtone + vibration directly so it rings reliably even in background/locked.
        startRingtoneAndVibrate()

        val answerIntent = Intent(context, FakeCallActivity::class.java).apply {
            action = FakeCallActivity.ACTION_ANSWER
            putExtra(FakeCallActivity.EXTRA_CALLER_NAME, displayName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val declineIntent = Intent(context, ProtectionService::class.java).apply {
            action = ProtectionService.ACTION_DECLINE_FAKE_CALL
        }
        val fullScreenIntent = Intent(context, FakeCallActivity::class.java).apply {
            putExtra(FakeCallActivity.EXTRA_CALLER_NAME, displayName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val answerPi = PendingIntent.getActivity(
            context, 2001, answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val declinePi = PendingIntent.getService(
            context, 2002, declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val fsPi = PendingIntent.getActivity(
            context, 2003, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Note: Standard CATEGORY_CALL notification with setFullScreenIntent avoids
        // Android 12–16 CallStyle.forIncomingCall IllegalArgumentException on nm.notify().
        val notification = NotificationCompat.Builder(context, NotificationChannels.FAKE_CALL)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(displayName)
            .setContentText("Incoming call…")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fsPi)
            .setFullScreenIntent(fsPi, true)
            .addAction(R.drawable.ic_call_end, "Decline", declinePi)
            .addAction(R.drawable.ic_call, "Answer", answerPi)
            .build()

        if (Permissions.hasNotifications(context)) {
            runCatching { nm.notify(NOTIFICATION_ID, notification) }
                .onSuccess { android.util.Log.i("FakeCallManager", "Posted fake call FSI notification") }
                .onFailure { android.util.Log.e("FakeCallManager", "Failed to post fake call notification", it) }
        } else {
            android.util.Log.w("FakeCallManager", "POST_NOTIFICATIONS not granted")
        }

        // Also launch FakeCallActivity directly (succeeds when foregrounded OR when
        // Display over other apps / SYSTEM_ALERT_WINDOW is granted in the background).
        runCatching { context.startActivity(fullScreenIntent) }
            .onFailure { android.util.Log.w("FakeCallManager", "Direct startActivity blocked (relying on FSI)", it) }
    }

    fun stopRingtone() {
        autoStopJob?.cancel()
        autoStopJob = null
        runCatching { ringtonePlayer?.stop() }
        runCatching { ringtonePlayer?.release() }
        ringtonePlayer = null
        cancelVibration()
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    fun cancel() {
        scheduledJob?.cancel()
        scheduledJob = null
        stopRingtone()
        context.sendBroadcast(Intent(FakeCallActivity.ACTION_DISMISS_BROADCAST).setPackage(context.packageName))
    }

    private fun startRingtoneAndVibrate() {
        stopRingtoneOnly()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtonePlayer = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure { android.util.Log.e("FakeCallManager", "Ringtone playback failed", it) }

        runCatching {
            val pattern = longArrayOf(0, 800, 600)
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }

        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(45_000L)
            stopRingtone()
        }
    }

    private fun stopRingtoneOnly() {
        runCatching { ringtonePlayer?.stop() }
        runCatching { ringtonePlayer?.release() }
        ringtonePlayer = null
        cancelVibration()
    }

    private fun cancelVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            vibrator?.cancel()
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly() {
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java) ?: return
            if (!pm.isInteractive) {
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "safehands:fakecall_wake",
                )
                wl.acquire(5_000L)
            }
        }
    }

    companion object {
        const val NOTIFICATION_ID = 4101
    }
}
