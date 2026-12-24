package com.hxh.besafe.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.data.model.IncidentLevel

/**
 * Debug-only receiver to simulate ESP32 BLE button presses without hardware:
 *   adb shell am broadcast -a com.hxh.besafe.DEBUG_BUTTON --ei level 2
 */
class DebugBleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? BeSafeApp ?: return
        when (intent.action) {
            ACTION_DEBUG_BUTTON -> {
                val level = IncidentLevel.fromCode(intent.getIntExtra("level", 1)) ?: return
                app.container.bleManager.simulateButtonEvent(level)
            }
            ACTION_DEBUG_CONNECT -> {
                val connected = intent.getBooleanExtra("connected", true)
                app.container.bleManager.simulateConnection(connected)
            }
        }
    }

    companion object {
        const val ACTION_DEBUG_BUTTON = "com.hxh.besafe.DEBUG_BUTTON"
        const val ACTION_DEBUG_CONNECT = "com.hxh.besafe.DEBUG_CONNECT"
    }
}
