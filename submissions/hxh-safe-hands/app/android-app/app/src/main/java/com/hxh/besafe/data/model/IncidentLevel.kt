package com.hxh.besafe.data.model

import androidx.annotation.Keep

@Keep
enum class IncidentLevel(
    val code: Int,
    val label: String,
    val shortLabel: String,
    val actionSummary: String,
    val emblemColorHex: Int,
) {
    WARNING(
        code = 1,
        label = "1. Warning — Fake Call Alarm",
        shortLabel = "Warning",
        actionSummary = "Discreet incoming call & live GPS",
        emblemColorHex = 0xFFE8A317.toInt(),
    ),
    DANGER(
        code = 2,
        label = "2. Danger — Video Record",
        shortLabel = "Danger",
        actionSummary = "Silent video saved on phone & live GPS",
        emblemColorHex = 0xFFE8711A.toInt(),
    ),
    CATASTROPHE(
        code = 3,
        label = "3. Catastrophe — Call Favourites",
        shortLabel = "Catastrophe",
        actionSummary = "Sequential calls, video & highest alert",
        emblemColorHex = 0xFFC62828.toInt(),
    );

    companion object {
        fun fromCode(code: Int): IncidentLevel? = entries.firstOrNull { it.code == code }
    }
}
