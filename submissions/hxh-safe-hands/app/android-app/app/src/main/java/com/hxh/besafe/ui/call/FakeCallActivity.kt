package com.hxh.besafe.ui.call

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.hxh.besafe.databinding.ActivityFakeCallBinding
import com.hxh.besafe.engine.FakeCallManager
import com.hxh.besafe.service.ProtectionService

class FakeCallActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFakeCallBinding

    private val dismissReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityFakeCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val caller = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty().ifBlank { "Mom" }
        binding.tvCallerName.text = caller
        binding.tvCallerInitial.text = caller.first().uppercase()

        ContextCompat.registerReceiver(
            this,
            dismissReceiver,
            IntentFilter(ACTION_DISMISS_BROADCAST),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        binding.fabAnswer.setOnClickListener { answerCall() }
        binding.fabDecline.setOnClickListener { endCall() }
        binding.fabEndCall.setOnClickListener { endCall() }

        when (intent.action) {
            ACTION_ANSWER -> answerCall()
            ACTION_DECLINE -> endCall()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when (intent.action) {
            ACTION_ANSWER -> answerCall()
            ACTION_DECLINE -> endCall()
        }
    }

    private fun stopServiceRingtone() {
        ProtectionService.stopFakeCallRingtone(this)
        getSystemService(NotificationManager::class.java)?.cancel(FakeCallManager.NOTIFICATION_ID)
    }

    private fun answerCall() {
        stopServiceRingtone()
        binding.tvCallStatus.text = "Connected"
        binding.chronometerCall.visibility = View.VISIBLE
        binding.chronometerCall.base = SystemClock.elapsedRealtime()
        binding.chronometerCall.start()
        binding.rowIncomingActions.visibility = View.GONE
        binding.fabEndCall.visibility = View.VISIBLE
    }

    private fun endCall() {
        stopServiceRingtone()
        binding.chronometerCall.stop()
        finish()
    }

    override fun onDestroy() {
        stopServiceRingtone()
        runCatching { unregisterReceiver(dismissReceiver) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_ANSWER = "com.hxh.besafe.FAKE_CALL_ANSWER"
        const val ACTION_DECLINE = "com.hxh.besafe.FAKE_CALL_DECLINE"
        const val ACTION_DISMISS_BROADCAST = "com.hxh.besafe.FAKE_CALL_DISMISS"
        const val EXTRA_CALLER_NAME = "extra_caller_name"
    }
}
