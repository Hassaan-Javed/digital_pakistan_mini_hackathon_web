package com.hxh.besafe.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.ui.call.IncidentAlertActivity
import com.hxh.besafe.util.NotificationChannels
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlertMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = application as? BeSafeApp ?: return
        CoroutineScope(Dispatchers.IO).launch {
            app.container.authRepository.uploadFcmToken(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["type"] != "incident_alert") return

        val incidentId = data["incidentId"].orEmpty()
        val levelCode = data["level"]?.toIntOrNull() ?: 1
        val level = IncidentLevel.fromCode(levelCode) ?: IncidentLevel.WARNING
        val victimName = data["victimName"] ?: "SafeHands user"
        val status = data["status"] ?: Incident.STATUS_ACTIVE
        val statusMessage = data["statusMessage"].orEmpty()

        if (status == Incident.STATUS_RESOLVED) {
            AlertSoundService.stop(this)
            getSystemService(NotificationManager::class.java)?.cancel(ALERT_NOTIFICATION_ID)
            return
        }

        // Start alarm sound immediately (USAGE_ALARM, looping >= 30 s).
        AlertSoundService.play(this, level, victimName)

        val alertIntent = Intent(this, IncidentAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(IncidentAlertActivity.EXTRA_INCIDENT_ID, incidentId)
            putExtra(IncidentAlertActivity.EXTRA_LEVEL, level.code)
            putExtra(IncidentAlertActivity.EXTRA_VICTIM_NAME, victimName)
            putExtra(IncidentAlertActivity.EXTRA_STATUS_MESSAGE, statusMessage)
        }
        val openPi = PendingIntent.getActivity(
            this, 6001,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_INCIDENT_ID, incidentId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val fsPi = PendingIntent.getActivity(
            this, 6002, alertIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val silencePi = PendingIntent.getService(
            this, 6003,
            Intent(this, AlertSoundService::class.java).setAction(AlertSoundService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = if (statusMessage.isNotBlank()) {
            "${level.shortLabel}: \"$statusMessage\""
        } else {
            level.label
        }

        val notification = NotificationCompat.Builder(this, NotificationChannels.INCIDENT_ALERT)
            .setSmallIcon(R.drawable.ic_notifications_active)
            .setContentTitle("$victimName needs help!")
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(true) // Sound comes from AlertSoundService
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_volume_off, "Silence", silencePi)
            .apply {
                if (Permissions.canUseFullScreenIntent(this@AlertMessagingService)) {
                    setFullScreenIntent(fsPi, true)
                }
            }
            .build()

        if (Permissions.hasNotifications(this)) {
            runCatching {
                getSystemService(NotificationManager::class.java)?.notify(ALERT_NOTIFICATION_ID, notification)
            }
        }
    }

    companion object {
        const val ALERT_NOTIFICATION_ID = 4501
    }
}
