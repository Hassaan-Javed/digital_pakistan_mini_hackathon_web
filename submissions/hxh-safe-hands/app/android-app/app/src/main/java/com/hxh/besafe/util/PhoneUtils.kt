package com.hxh.besafe.util

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

object PhoneUtils {
    private val BLOCKED_SHORT_CODES = setOf(
        "15", "16", "112", "115", "118", "123", "911", "999", "1122", "101", "100", "102"
    )

    fun normalizeToE164(raw: String, defaultCountryIso: String = "PK"): String {
        val trimmed = raw.trim().replace(Regex("[\\s\\-()]"), "")
        if (trimmed.isEmpty()) return ""
        val formatted = runCatching {
            PhoneNumberUtils.formatNumberToE164(trimmed, defaultCountryIso)
        }.getOrNull()
        if (!formatted.isNullOrBlank()) return formatted

        // Fallback pure-Kotlin PK normalization (also works in JVM unit tests).
        return when {
            trimmed.startsWith("+") -> trimmed
            trimmed.startsWith("00") -> "+${trimmed.drop(2)}"
            defaultCountryIso.equals("PK", ignoreCase = true) && trimmed.startsWith("0") && trimmed.length >= 10 ->
                "+92${trimmed.drop(1)}"
            defaultCountryIso.equals("PK", ignoreCase = true) && trimmed.startsWith("3") && trimmed.length == 10 ->
                "+92$trimmed"
            else -> trimmed
        }
    }

    fun isBlockedEmergencyNumber(raw: String, context: Context? = null): Boolean {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        if (digits in BLOCKED_SHORT_CODES) return true
        val stripped = digits.trimStart('0')
        if (stripped in BLOCKED_SHORT_CODES) return true
        if (context != null) {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val sysEmergency = runCatching {
                @Suppress("DEPRECATION")
                tm?.isEmergencyNumber(raw) == true
            }.getOrDefault(false)
            if (sysEmergency) return true
        }
        return false
    }

    fun formatDistanceMeters(meters: Float): String {
        return if (meters < 1000f) {
            "${meters.toInt()} m"
        } else {
            String.format(Locale.getDefault(), "%.1f km", meters / 1000f)
        }
    }

    fun formatElapsed(millis: Long): String {
        val totalSec = (millis.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }
}
