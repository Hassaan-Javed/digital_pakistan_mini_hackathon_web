package com.hxh.besafe.ui.common

import android.content.Context
import android.text.format.DateUtils
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import com.hxh.besafe.R
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.databinding.ViewIncidentCardBinding

class IncidentCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    val binding: ViewIncidentCardBinding =
        ViewIncidentCardBinding.inflate(LayoutInflater.from(context), this, true)

    var onCardClick: ((Incident) -> Unit)? = null
    var onCallClick: ((Incident) -> Unit)? = null
    var onNavigateClick: ((Incident) -> Unit)? = null
    var onRespondClick: ((Incident) -> Unit)? = null
    var onSilenceClick: ((Incident) -> Unit)? = null

    fun bind(incident: Incident, currentUserUid: String) {
        val initials = incident.victimName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "U" }

        binding.tvAvatar.text = initials
        binding.ivEmblem.setImageDrawable(EmblemDrawable(incident.incidentLevel))
        binding.tvName.text = incident.victimName.ifBlank { "Protected user" }
        binding.tvLevel.text = "Level ${incident.level} — ${incident.incidentLevel.shortLabel} (${
            when (incident.level) {
                1 -> "Fake Call"
                2 -> "Video Recording"
                else -> "Calling Favourites"
            }
        })"

        val stale = incident.isStale()
        binding.chipGps.text = when {
            !incident.isActive -> "Resolved"
            !incident.hasLocation -> context.getString(R.string.locating)
            stale -> context.getString(R.string.stale_location)
            else -> context.getString(R.string.live_gps)
        }

        if (incident.statusMessage.isNotBlank()) {
            binding.tvStatusMessage.text = "\"${incident.statusMessage}\""
            val rel = if (incident.statusMessageUpdatedAtMs > 0L) {
                "Updated ${DateUtils.getRelativeTimeSpanString(incident.statusMessageUpdatedAtMs)}"
            } else {
                "Live status"
            }
            binding.tvStatusTime.text = rel
        } else {
            binding.tvStatusMessage.text = context.getString(R.string.status_none_yet)
            binding.tvStatusTime.text = "Live status"
        }

        binding.tvBattery.text = incident.batteryPct?.let { "$it% bat" } ?: "-- bat"

        val firstName = incident.victimName.substringBefore(" ").ifBlank { "victim" }
        binding.btnCall.text = context.getString(R.string.btn_call_name, firstName)
        binding.btnCall.isEnabled = !incident.victimPhone.isNullOrBlank()
        binding.btnNavigate.isEnabled = incident.hasLocation

        val alreadyAck = currentUserUid in incident.ackBy
        binding.btnResponding.text = if (alreadyAck) "Responding ✓" else context.getString(R.string.btn_responding)
        binding.btnResponding.isEnabled = incident.isActive && !alreadyAck
        binding.rowAck.visibility = if (incident.isActive) View.VISIBLE else View.GONE

        binding.root.setOnClickListener { onCardClick?.invoke(incident) }
        binding.btnCall.setOnClickListener { onCallClick?.invoke(incident) }
        binding.btnNavigate.setOnClickListener { onNavigateClick?.invoke(incident) }
        binding.btnResponding.setOnClickListener { onRespondClick?.invoke(incident) }
        binding.btnSilence.setOnClickListener { onSilenceClick?.invoke(incident) }
    }
}
