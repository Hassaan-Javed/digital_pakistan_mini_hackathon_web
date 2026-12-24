package com.hxh.besafe.ui.call

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.hxh.besafe.MainActivity
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.databinding.ActivityIncidentAlertBinding
import com.hxh.besafe.service.AlertSoundService
import com.hxh.besafe.ui.common.EmblemDrawable

class IncidentAlertActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIncidentAlertBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityIncidentAlertBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val incidentId = intent.getStringExtra(EXTRA_INCIDENT_ID).orEmpty()
        val level = IncidentLevel.fromCode(intent.getIntExtra(EXTRA_LEVEL, 1)) ?: IncidentLevel.WARNING
        val victimName = intent.getStringExtra(EXTRA_VICTIM_NAME).orEmpty().ifBlank { "Protected user" }
        val statusMessage = intent.getStringExtra(EXTRA_STATUS_MESSAGE).orEmpty()

        binding.ivAlertEmblem.setImageDrawable(EmblemDrawable(level))
        binding.tvAlertLevel.text = level.label
        binding.tvAlertVictim.text = victimName
        binding.tvAlertMessage.text = if (statusMessage.isNotBlank()) {
            "\"$statusMessage\""
        } else {
            "Open the live map to view location and respond."
        }

        binding.btnOpenAlert.setOnClickListener {
            AlertSoundService.stop(this)
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_INCIDENT_ID, incidentId)
                }
            )
            finish()
        }

        binding.btnSilenceAlert.setOnClickListener {
            AlertSoundService.stop(this)
            finish()
        }
    }

    companion object {
        const val EXTRA_INCIDENT_ID = "extra_incident_id"
        const val EXTRA_LEVEL = "extra_level"
        const val EXTRA_VICTIM_NAME = "extra_victim_name"
        const val EXTRA_STATUS_MESSAGE = "extra_status_message"
    }
}
