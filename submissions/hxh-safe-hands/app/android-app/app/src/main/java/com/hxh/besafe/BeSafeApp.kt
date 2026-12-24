package com.hxh.besafe

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.hxh.besafe.ble.BleManager
import com.hxh.besafe.ble.CompanionPairing
import com.hxh.besafe.ble.ManualScanner
import com.hxh.besafe.data.local.ActiveIncidentStore
import com.hxh.besafe.data.local.ContactStore
import com.hxh.besafe.data.local.PairedDeviceStore
import com.hxh.besafe.data.local.SettingsStore
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.data.remote.ApiClient
import com.hxh.besafe.data.remote.AuthRepository
import com.hxh.besafe.data.remote.IncidentRepository
import com.hxh.besafe.data.remote.LinkRepository
import com.hxh.besafe.data.remote.LocalDemoBackend
import com.hxh.besafe.data.remote.StatusRepository
import com.hxh.besafe.engine.ActiveIncidentSnapshot
import com.hxh.besafe.engine.IncidentActionHandler
import com.hxh.besafe.engine.IncidentCoordinator
import com.hxh.besafe.util.NotificationChannels
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class AppContainer(private val context: Context) {
    val contactStore = ContactStore(context)
    val settingsStore = SettingsStore(context)
    val pairedDeviceStore = PairedDeviceStore(context)
    val activeIncidentStore = ActiveIncidentStore(context)

    val demoBackend = LocalDemoBackend()
    val authRepository = AuthRepository(context, demoBackend)
    val apiClient = ApiClient(authRepository, settingsStore)
    val incidentRepository = IncidentRepository(context, authRepository, demoBackend)
    val statusRepository = StatusRepository(context, authRepository, demoBackend)
    val linkRepository = LinkRepository(context, authRepository, apiClient, demoBackend)

    val bleManager = BleManager(context, pairedDeviceStore)
    val manualScanner = ManualScanner(context)
    val companionPairing = CompanionPairing(context)

    @Volatile private var serviceHandler: IncidentActionHandler? = null

    val coordinator = IncidentCoordinator(
        handler = object : IncidentActionHandler {
            override fun onIncidentStarted(snapshot: ActiveIncidentSnapshot) {
                serviceHandler?.onIncidentStarted(snapshot) ?: run {
                    // Fallback when triggered without an active ProtectionService.
                    val user = authRepository.currentUser.value
                    incidentRepository.createIncident(
                        Incident(
                            id = snapshot.incidentId,
                            victimUid = user?.uid ?: "demo_victim_uid",
                            victimName = user?.displayName ?: "Ayesha",
                            level = snapshot.level.code,
                            createdAtMs = snapshot.startedAtEpochMs,
                            updatedAtMs = snapshot.startedAtEpochMs,
                        )
                    )
                }
            }

            override fun onIncidentUpgraded(snapshot: ActiveIncidentSnapshot, from: IncidentLevel) {
                serviceHandler?.onIncidentUpgraded(snapshot, from)
                    ?: incidentRepository.upgradeLevel(snapshot.incidentId, snapshot.level.code)
            }

            override fun onIncidentResolved(incidentId: String) {
                serviceHandler?.onIncidentResolved(incidentId)
                    ?: incidentRepository.resolveIncident(
                        incidentId,
                        authRepository.currentUser.value?.uid ?: "demo_victim_uid",
                    )
            }
        }
    )

    fun attachServiceHandler(handler: IncidentActionHandler) {
        serviceHandler = handler
    }

    fun detachServiceHandler(handler: IncidentActionHandler) {
        if (serviceHandler === handler) serviceHandler = null
    }

    init {
        // Fallback collector: if a BLE button press arrives while ProtectionService isn't
        // running yet, start ProtectionService immediately so FakeCall/GPS/Video still fire.
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main
        ).launch {
            bleManager.buttonEvents.collect { event ->
                if (!com.hxh.besafe.service.ProtectionService.isRunning) {
                    runCatching {
                        com.hxh.besafe.service.ProtectionService.trigger(context, event.level)
                    }
                }
            }
        }
    }
}

class BeSafeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // D6: Fixed light Deep Plum theme.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        NotificationChannels.createAll(this)
        runCatching { MapLibre.getInstance(this) }
        container = AppContainer(this)
    }
}
