package com.hxh.besafe.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hxh.besafe.data.model.AppRole
import com.hxh.besafe.data.model.AppSettings
import com.hxh.besafe.data.model.PairedWearable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "safehands_settings")
private val Context.deviceDataStore: DataStore<Preferences> by preferencesDataStore(name = "safehands_device")
private val Context.activeIncidentDataStore: DataStore<Preferences> by preferencesDataStore(name = "safehands_active")

class SettingsStore(private val context: Context) {
    private val keyRole = stringPreferencesKey("active_role")
    private val keyFakeCaller = stringPreferencesKey("fake_caller_name")
    private val keySharePhone = booleanPreferencesKey("share_phone")
    private val keySaveGallery = booleanPreferencesKey("save_gallery")
    private val keyProtectionOn = booleanPreferencesKey("protection_on")
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_done")
    private val keyDemoName = stringPreferencesKey("demo_display_name")
    private val keyOwnPhone = stringPreferencesKey("own_phone")
    private val keyApiBaseUrl = stringPreferencesKey("api_base_url")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            activeRole = runCatching { AppRole.valueOf(p[keyRole] ?: "VICTIM") }.getOrDefault(AppRole.VICTIM),
            fakeCallerName = p[keyFakeCaller] ?: "Mom",
            sharePhoneWithRescuers = p[keySharePhone] ?: true,
            saveVideoToGallery = p[keySaveGallery] ?: false,
            protectionModeEnabled = p[keyProtectionOn] ?: false,
            onboardingComplete = p[keyOnboardingDone] ?: false,
            demoDisplayName = p[keyDemoName] ?: "Ayesha",
            ownPhone = p[keyOwnPhone] ?: "",
            apiBaseUrl = p[keyApiBaseUrl] ?: "",
        )
    }

    suspend fun setActiveRole(role: AppRole) {
        context.settingsDataStore.edit { it[keyRole] = role.name }
    }

    suspend fun setFakeCallerName(name: String) {
        context.settingsDataStore.edit { it[keyFakeCaller] = name.trim().ifEmpty { "Mom" } }
    }

    suspend fun setSharePhone(enabled: Boolean) {
        context.settingsDataStore.edit { it[keySharePhone] = enabled }
    }

    suspend fun setSaveVideoToGallery(enabled: Boolean) {
        context.settingsDataStore.edit { it[keySaveGallery] = enabled }
    }

    suspend fun setProtectionModeEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyProtectionOn] = enabled }
    }

    suspend fun setOnboardingComplete(done: Boolean) {
        context.settingsDataStore.edit { it[keyOnboardingDone] = done }
    }

    suspend fun setDemoDisplayName(name: String) {
        context.settingsDataStore.edit { it[keyDemoName] = name.trim().ifEmpty { "Ayesha" } }
    }

    suspend fun setOwnPhone(phone: String) {
        context.settingsDataStore.edit { it[keyOwnPhone] = phone.trim() }
    }

    suspend fun setApiBaseUrl(url: String) {
        context.settingsDataStore.edit { it[keyApiBaseUrl] = url.trim().trimEnd('/') }
    }
}

class PairedDeviceStore(private val context: Context) {
    private val keyMac = stringPreferencesKey("mac")
    private val keyName = stringPreferencesKey("name")
    private val keyAssocId = intPreferencesKey("cdm_assoc_id")

    val pairedDevice: Flow<PairedWearable> = context.deviceDataStore.data.map { p ->
        PairedWearable(
            macAddress = p[keyMac] ?: "",
            name = p[keyName] ?: "",
            cdmAssociationId = p[keyAssocId] ?: -1,
        )
    }

    suspend fun save(mac: String, name: String, cdmAssociationId: Int = -1) {
        context.deviceDataStore.edit {
            it[keyMac] = mac
            it[keyName] = name
            it[keyAssocId] = cdmAssociationId
        }
    }

    suspend fun clear() {
        context.deviceDataStore.edit { it.clear() }
    }
}

data class PersistedActiveIncident(
    val incidentId: String = "",
    val level: Int = 0,
    val startedAtEpochMs: Long = 0L,
    val cascadeIndex: Int = 0,
) {
    val isActive: Boolean get() = incidentId.isNotBlank() && level in 1..3
}

class ActiveIncidentStore(private val context: Context) {
    private val keyId = stringPreferencesKey("incident_id")
    private val keyLevel = intPreferencesKey("level")
    private val keyStartedAt = longPreferencesKey("started_at")
    private val keyCascadeIdx = intPreferencesKey("cascade_index")

    val current: Flow<PersistedActiveIncident> = context.activeIncidentDataStore.data.map { p ->
        PersistedActiveIncident(
            incidentId = p[keyId] ?: "",
            level = p[keyLevel] ?: 0,
            startedAtEpochMs = p[keyStartedAt] ?: 0L,
            cascadeIndex = p[keyCascadeIdx] ?: 0,
        )
    }

    suspend fun save(state: PersistedActiveIncident) {
        context.activeIncidentDataStore.edit {
            it[keyId] = state.incidentId
            it[keyLevel] = state.level
            it[keyStartedAt] = state.startedAtEpochMs
            it[keyCascadeIdx] = state.cascadeIndex
        }
    }

    suspend fun clear() {
        context.activeIncidentDataStore.edit { it.clear() }
    }
}
