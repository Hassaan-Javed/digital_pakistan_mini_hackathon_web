package com.hxh.besafe.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

object NotificationChannels {
    const val PROTECTION = "protection_v1"
    const val WEARABLE = "wearable_v1"
    const val FAKE_CALL = "fake_call_v2"
    const val INCIDENT_ALERT = "incident_alert_v1"
    const val ALERT_PLAYBACK = "alert_playback_v1"
    const val SYNC = "sync_v1"

    fun createAll(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val protection = NotificationChannel(
            PROTECTION,
            "Protection Mode",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps SafeHands ready for wearable and emergency button alerts"
            setShowBadge(false)
            setSound(null, null)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }

        val wearable = NotificationChannel(
            WEARABLE,
            "Wearable Status",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Wearable connection and Protection Mode reminders"
        }

        // High-importance silent channel for Fake Call so FakeCallManager plays the looping
        // ringtone once without double audio and full-screen intent works on every Android version.
        val fakeCall = NotificationChannel(
            FAKE_CALL,
            "Incoming Call",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Warning-level discreet incoming call"
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600, 800)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        // Silent channel so AlertSoundService plays USAGE_ALARM without double audio.
        val incidentAlert = NotificationChannel(
            INCIDENT_ALERT,
            "Emergency Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "High-priority alerts from protected contacts"
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setAllowBubbles(false)
            }
        }

        val alertPlayback = NotificationChannel(
            ALERT_PLAYBACK,
            "Alert Alarm Sound",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active alarm sound playback indicator"
            setSound(null, null)
            setShowBadge(false)
        }

        val sync = NotificationChannel(
            SYNC,
            "Background Sync",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            setSound(null, null)
            setShowBadge(false)
        }

        nm.createNotificationChannels(
            listOf(protection, wearable, fakeCall, incidentAlert, alertPlayback, sync)
        )
    }
}
