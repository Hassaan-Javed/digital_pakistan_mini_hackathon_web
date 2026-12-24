package com.hxh.besafe.data.model

import androidx.annotation.Keep

@Keep
data class Contact(
    val id: String = "",
    val name: String = "",
    val phone: String = "",
    val relation: String = "Friend",
    val order: Int = 0,
) {
    val initials: String
        get() = name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    val orderLabel: String
        get() = when (order + 1) {
            1 -> "1st"
            2 -> "2nd"
            3 -> "3rd"
            else -> "${order + 1}th"
        }
}

@Keep
data class LinkedUser(
    val linkId: String = "",
    val victimUid: String = "",
    val victimName: String = "",
    val rescuerUid: String = "",
    val rescuerName: String = "",
    val createdAtMs: Long = 0L,
)

@Keep
data class UserStatus(
    val victimUid: String = "",
    val victimName: String = "",
    val message: String = "",
    val rescuerUids: List<String> = emptyList(),
    val updatedAtMs: Long = 0L,
    val hasPendingWrites: Boolean = false,
)

@Keep
enum class AppRole {
    VICTIM,
    RESCUER,
}

data class AppSettings(
    val activeRole: AppRole = AppRole.VICTIM,
    val fakeCallerName: String = "Mom",
    val sharePhoneWithRescuers: Boolean = true,
    val saveVideoToGallery: Boolean = false,
    val protectionModeEnabled: Boolean = false,
    val onboardingComplete: Boolean = false,
    val demoDisplayName: String = "Ayesha",
    val ownPhone: String = "",
    val apiBaseUrl: String = "",
)

data class AuthUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val isDemo: Boolean = false,
)

data class PairedWearable(
    val macAddress: String = "",
    val name: String = "",
    val cdmAssociationId: Int = -1,
) {
    val isPaired: Boolean get() = macAddress.isNotBlank()
}
