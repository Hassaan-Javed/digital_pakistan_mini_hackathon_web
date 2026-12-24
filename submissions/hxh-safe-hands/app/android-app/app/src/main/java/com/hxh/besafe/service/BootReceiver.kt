package com.hxh.besafe.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.util.NotificationChannels
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Android 15+ blocks camera/microphone/media FGS launches from BOOT_COMPLETED.
 * Post a reminder notification so the user can re-enable Protection Mode cleanly.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? BeSafeApp ?: return@launch
                val wasEnabled = app.container.settingsStore.settings.first().protectionModeEnabled
                if (wasEnabled && Permissions.hasNotifications(context)) {
                    postPausedNotification(context)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val REMINDER_ID = 4301

        fun postPausedNotification(context: Context) {
            val openPi = PendingIntent.getActivity(
                context, 4301,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, NotificationChannels.WEARABLE)
                .setSmallIcon(R.drawable.ic_shield_person)
                .setContentTitle("Protection paused")
                .setContentText("Tap to open SafeHands and resume Protection Mode")
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .build()
            context.getSystemService(NotificationManager::class.java)?.notify(REMINDER_ID, notification)
        }
    }
}
