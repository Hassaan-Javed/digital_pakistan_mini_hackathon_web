package com.hxh.besafe.data.model

import androidx.annotation.Keep

@Keep
data class Incident(
    val id: String = "",
    val victimUid: String = "",
    val victimName: String = "",
    val victimPhone: String? = null,
    val level: Int = 1,
    val status: String = STATUS_ACTIVE,
    val statusMessage: String = "",
    val statusMessageUpdatedAtMs: Long = 0L,
    val rescuerUids: List<String> = emptyList(),
    val ackBy: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyM: Double? = null,
    val batteryPct: Int? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val resolvedAtMs: Long? = null,
    val lastAlertedLevel: Int = 0,
    val hasPendingWrites: Boolean = false,
) {
    val incidentLevel: IncidentLevel
        get() = IncidentLevel.fromCode(level) ?: IncidentLevel.WARNING

    val isActive: Boolean get() = status == STATUS_ACTIVE

    val hasLocation: Boolean get() = latitude != null && longitude != null

    fun isStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isActive || updatedAtMs <= 0L) return false
        return (nowMs - updatedAtMs) > STALE_THRESHOLD_MS
    }

    companion object {
        const val STATUS_ACTIVE = "active"
        const val STATUS_RESOLVED = "resolved"
        const val STALE_THRESHOLD_MS = 60_000L
        const val MAX_STATUS_MESSAGE_LEN = 200
    }
}
