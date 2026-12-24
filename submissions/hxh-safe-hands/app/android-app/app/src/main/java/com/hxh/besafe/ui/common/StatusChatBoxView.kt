package com.hxh.besafe.ui.common

import android.content.Context
import android.text.format.DateFormat
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import com.google.android.material.chip.Chip
import com.hxh.besafe.R
import com.hxh.besafe.databinding.ViewStatusChatboxBinding
import java.util.Date

class StatusChatBoxView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    val binding: ViewStatusChatboxBinding =
        ViewStatusChatboxBinding.inflate(LayoutInflater.from(context), this, true)

    var onSendMessage: ((String) -> Unit)? = null

    init {
        val presets = listOf(
            R.string.preset_followed,
            R.string.preset_kidnapped,
            R.string.preset_unsafe,
            R.string.preset_vehicle,
        )
        presets.forEach { strRes ->
            val text = context.getString(strRes)
            val chip = Chip(context).apply {
                this.text = text
                isCheckable = false
                setChipBackgroundColorResource(R.color.plum_surface_container)
                setChipStrokeColorResource(R.color.plum_outline_variant)
                chipStrokeWidth = resources.displayMetrics.density
                setTextColor(context.getColor(R.color.plum_on_surface))
                setOnClickListener {
                    binding.etStatus.setText(text)
                    binding.etStatus.setSelection(text.length)
                }
            }
            binding.chipGroupPresets.addView(chip)
        }

        binding.tilStatus.setEndIconOnClickListener { dispatchSend() }
        binding.etStatus.setOnEditorActionListener { _, _, _ ->
            dispatchSend()
            true
        }
    }

    private fun dispatchSend() {
        val msg = binding.etStatus.text?.toString()?.trim().orEmpty()
        if (msg.isEmpty()) return
        onSendMessage?.invoke(msg)
        binding.etStatus.setText("")
    }

    fun showCurrentStatus(message: String, updatedAtMs: Long, hasPendingWrites: Boolean) {
        if (message.isBlank()) {
            binding.tvCurrentStatus.text = context.getString(R.string.status_none_yet)
            binding.tilStatus.helperText = context.getString(R.string.status_idle_helper)
            return
        }
        binding.tvCurrentStatus.text = "\"$message\""
        val timeFmt = DateFormat.getTimeFormat(context)
        binding.tilStatus.helperText = when {
            hasPendingWrites -> context.getString(R.string.status_sending)
            updatedAtMs > 0L -> context.getString(R.string.status_sent_at, timeFmt.format(Date(updatedAtMs)))
            else -> context.getString(R.string.status_idle_helper)
        }
    }
}
