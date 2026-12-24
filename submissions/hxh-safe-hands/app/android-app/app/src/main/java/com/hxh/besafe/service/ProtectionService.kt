package com.hxh.besafe.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.MainActivity
import com.hxh.besafe.R
import com.hxh.besafe.ble.BleState
import com.hxh.besafe.data.local.PersistedActiveIncident
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.data.work.AlertSyncWorker
import com.hxh.besafe.engine.ActiveIncidentSnapshot
import com.hxh.besafe.engine.CallCascadeManager
import com.hxh.besafe.engine.CoordinatorState
import com.hxh.besafe.engine.FakeCallManager
import com.hxh.besafe.engine.IncidentActionHandler
import com.hxh.besafe.engine.LocationTracker
import com.hxh.besafe.engine.TriggerSource
import com.hxh.besafe.engine.VideoRecorder
import com.hxh.besafe.util.BatteryReader
import com.hxh.besafe.util.NotificationChannels
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ProtectionService : LifecycleService(), IncidentActionHandler {

    private lateinit var app: BeSafeApp
    private lateinit var fakeCallManager: FakeCallManager
    private lateinit var videoRecorder: VideoRecorder
    private lateinit var locationTracker: LocationTracker
    private lateinit var callCascadeManager: CallCascadeManager
    private var incidentWakeLock: PowerManager.WakeLock? = null
    private var currentIncidentId: String? = null
    private var currentRescuerAcked = false

    override fun onCreate() {
        super.onCreate()
        app = application as BeSafeApp
        app.container.attachServiceHandler(this)

        fakeCallManager = FakeCallManager(this, lifecycleScope)
        videoRecorder = VideoRecorder(this, lifecycleScope) { isRecording, msg ->
            lifecycleScope.launch {
                app.container.coordinator.updateActive {
                    it.copy(isRecording = isRecording, recordingStatus = msg)
                }
            }
        }
        locationTracker = LocationTracker(this) { lat, lon, acc ->
            val id = currentIncidentId ?: return@LocationTracker
            val battery = BatteryReader.readPercent(this)
            app.container.incidentRepository.updateLocation(id, lat, lon, acc, battery)
            lifecycleScope.launch {
                app.container.coordinator.updateActive {
                    it.copy(lastLat = lat, lastLon = lon, lastAccuracyM = acc)
                }
            }
        }
        callCascadeManager = CallCascadeManager(
            context = this,
            scope = lifecycleScope,
            hasRescuerAck = { currentRescuerAcked },
            onStatus = { status ->
                lifecycleScope.launch {
                    app.container.coordinator.updateActive { it.copy(callStatus = status) }
                }
            }
        )

        // Forward BLE button events directly into IncidentCoordinator.
        lifecycleScope.launch {
            app.container.bleManager.buttonEvents.collect { event ->
                android.util.Log.i("ProtectionService", "BLE trigger received: level=${event.level} seq=${event.seq}")
                val src = if (event.isSimulated) TriggerSource.DebugSimulator else TriggerSource.WearableBle
                app.container.coordinator.onTrigger(event.level, src)
            }
        }

        // Update foreground notification line when BLE state changes.
        lifecycleScope.launch {
            app.container.bleManager.state.collect { bleState ->
                if (isRunning) {
                    val nm = getSystemService(android.app.NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID, buildNotification(bleState))
                }
            }
        }

        // Watch active incident for rescuer acknowledgements to stop call cascade.
        lifecycleScope.launch {
            app.container.coordinator.state.collect { state ->
                if (state is CoordinatorState.Active) {
                    currentRescuerAcked = state.incident.ackBy.isNotEmpty()
                } else {
                    currentRescuerAcked = false
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            stopSelf()
            return START_NOT_STICKY
        }

        val ok = startForegroundSafely()
        if (!ok) {
            BootReceiver.postPausedNotification(this)
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        app.container.bleManager.startMonitoring(protectionMode = true)

        when (intent?.action) {
            ACTION_TRIGGER -> {
                val level = IncidentLevel.fromCode(intent.getIntExtra(EXTRA_LEVEL, 1)) ?: IncidentLevel.WARNING
                lifecycleScope.launch {
                    app.container.coordinator.onTrigger(level, TriggerSource.Screen)
                }
            }
            ACTION_RESOLVE -> {
                lifecycleScope.launch {
                    app.container.coordinator.resolveCurrent()
                }
            }
            ACTION_STOP_CALLS -> {
                callCascadeManager.stop()
                lifecycleScope.launch {
                    app.container.coordinator.updateActive { it.copy(callStatus = "Call cascade stopped") }
                }
            }
            ACTION_STOP_FAKE_RINGTONE -> {
                fakeCallManager.stopRingtone()
            }
            ACTION_DECLINE_FAKE_CALL -> {
                fakeCallManager.cancel()
            }
            null -> {
                // Sticky restart after process death: restore active state if any.
                lifecycleScope.launch {
                    val saved = app.container.activeIncidentStore.current.first()
                    if (saved.isActive) {
                        val level = IncidentLevel.fromCode(saved.level) ?: IncidentLevel.WARNING
                        app.container.coordinator.restore(
                            ActiveIncidentSnapshot(
                                incidentId = saved.incidentId,
                                level = level,
                                startedAtEpochMs = saved.startedAtEpochMs,
                                source = TriggerSource.Screen,
                                recordingStatus = "Paused after restart — tap to resume",
                                callStatus = "Paused after restart",
                            )
                        )
                        currentIncidentId = saved.incidentId
                        locationTracker.start()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onIncidentStarted(snapshot: ActiveIncidentSnapshot) {
        currentIncidentId = snapshot.incidentId
        currentRescuerAcked = false
        acquireWakeLock()

        lifecycleScope.launch(Dispatchers.IO) {
            app.container.activeIncidentStore.save(
                PersistedActiveIncident(
                    incidentId = snapshot.incidentId,
                    level = snapshot.level.code,
                    startedAtEpochMs = snapshot.startedAtEpochMs,
                )
            )
            val user = app.container.authRepository.currentUser.value
            val settings = app.container.settingsStore.settings.first()
            val victimUid = user?.uid ?: "demo_victim_uid"
            val victimName = user?.displayName ?: settings.demoDisplayName
            val rescuers = withTimeoutOrNull(1_500L) {
                app.container.linkRepository.observeMyRescuers(victimUid).first()
            }.orEmpty().map { it.rescuerUid }
            val existingStatus = withTimeoutOrNull(1_500L) {
                app.container.statusRepository.observeOwnStatus(victimUid).first()
            }
            val initialFix = locationTracker.fetchBestImmediateLocation()
            if (initialFix != null) {
                app.container.coordinator.updateActive {
                    it.copy(
                        lastLat = initialFix.latitude,
                        lastLon = initialFix.longitude,
                        lastAccuracyM = initialFix.accuracy.toDouble(),
                    )
                }
            }

            val incident = Incident(
                id = snapshot.incidentId,
                victimUid = victimUid,
                victimName = victimName,
                victimPhone = if (settings.sharePhoneWithRescuers) settings.ownPhone.ifBlank { null } else null,
                level = snapshot.level.code,
                status = Incident.STATUS_ACTIVE,
                statusMessage = existingStatus?.message.orEmpty(),
                statusMessageUpdatedAtMs = existingStatus?.updatedAtMs ?: 0L,
                rescuerUids = rescuers,
                latitude = initialFix?.latitude,
                longitude = initialFix?.longitude,
                accuracyM = initialFix?.accuracy?.toDouble(),
                batteryPct = BatteryReader.readPercent(this@ProtectionService),
                createdAtMs = snapshot.startedAtEpochMs,
                updatedAtMs = snapshot.startedAtEpochMs,
            )
            app.container.incidentRepository.createIncident(incident)
            AlertSyncWorker.enqueue(this@ProtectionService, snapshot.incidentId, snapshot.level.code)

            // Start continuous GPS updates after createIncident() is queued so updateLocation()
            // never updates a non-existent incidents/{id} document.
            withContext(Dispatchers.Main) {
                if (currentIncidentId == snapshot.incidentId) {
                    locationTracker.start(seedAlreadyWritten = initialFix)
                }
            }
        }

        applyLevelActions(snapshot, previous = null)
    }

    override fun onIncidentUpgraded(snapshot: ActiveIncidentSnapshot, from: IncidentLevel) {
        app.container.incidentRepository.upgradeLevel(snapshot.incidentId, snapshot.level.code)
        AlertSyncWorker.enqueue(this, snapshot.incidentId, snapshot.level.code)
        lifecycleScope.launch(Dispatchers.IO) {
            app.container.activeIncidentStore.save(
                PersistedActiveIncident(
                    incidentId = snapshot.incidentId,
                    level = snapshot.level.code,
                    startedAtEpochMs = snapshot.startedAtEpochMs,
                )
            )
        }
        applyLevelActions(snapshot, previous = from)
    }

    override fun onIncidentResolved(incidentId: String) {
        fakeCallManager.cancel()
        videoRecorder.stop()
        callCascadeManager.stop()
        locationTracker.stop()
        releaseWakeLock()
        currentIncidentId = null
        currentRescuerAcked = false

        lifecycleScope.launch(Dispatchers.IO) {
            val uid = app.container.authRepository.currentUser.value?.uid ?: "demo_victim_uid"
            app.container.incidentRepository.resolveIncident(incidentId, uid)
            app.container.activeIncidentStore.clear()
        }
    }

    private fun applyLevelActions(snapshot: ActiveIncidentSnapshot, previous: IncidentLevel?) {
        lifecycleScope.launch {
            val settings = app.container.settingsStore.settings.first()
            val contacts = app.container.contactStore.contacts.first()

            when (snapshot.level) {
                IncidentLevel.WARNING -> {
                    fakeCallManager.schedule(settings.fakeCallerName, delayMs = 5_000L)
                }
                IncidentLevel.DANGER -> {
                    if (previous == IncidentLevel.WARNING) fakeCallManager.cancel()
                    videoRecorder.start(
                        lifecycleOwner = this@ProtectionService,
                        incidentId = snapshot.incidentId,
                        saveCopyToGallery = settings.saveVideoToGallery,
                    )
                }
                IncidentLevel.CATASTROPHE -> {
                    if (previous == IncidentLevel.WARNING) fakeCallManager.cancel()
                    videoRecorder.start(
                        lifecycleOwner = this@ProtectionService,
                        incidentId = snapshot.incidentId,
                        saveCopyToGallery = settings.saveVideoToGallery,
                    )
                    callCascadeManager.start(contacts)
                }
            }
        }
    }

    private fun startForegroundSafely(): Boolean {
        val notification = buildNotification(app.container.bleManager.state.value)
        val hasBt = Permissions.hasBluetoothConnect(this)
        val hasLoc = Permissions.hasLocation(this)
        val hasCam = Permissions.hasCamera(this)
        val hasMic = Permissions.hasMicrophone(this)

        var typeMask = 0
        if (hasBt) typeMask = typeMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (hasLoc) typeMask = typeMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (hasCam) typeMask = typeMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (hasMic) typeMask = typeMask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (typeMask == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            typeMask = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }

        android.util.Log.i(
            "ProtectionService",
            "Starting foreground: bt=$hasBt loc=$hasLoc cam=$hasCam mic=$hasMic mask=$typeMask",
        )

        val candidates = buildList {
            add(typeMask)
            if (hasBt) add(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            if (hasLoc) add(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
        }.distinct()

        for (mask in candidates) {
            val started = runCatching {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, mask)
                android.util.Log.i("ProtectionService", "Foreground started with mask=$mask")
                true
            }.onFailure { err ->
                android.util.Log.w("ProtectionService", "startForeground rejected mask=$mask", err)
            }.getOrDefault(false)
            if (started) return true
        }
        android.util.Log.e("ProtectionService", "All foreground service type candidates failed")
        return false
    }

    private fun buildNotification(bleState: BleState): Notification {
        val openPi = PendingIntent.getActivity(
            this, 4001,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val wearableText = when (bleState) {
            is BleState.Connected -> "Wearable connected (${bleState.deviceName})"
            is BleState.Connecting -> "Connecting to wearable…"
            is BleState.BluetoothOff -> "Bluetooth is off"
            is BleState.Disconnected -> "Wearable disconnected — retrying"
            BleState.Unpaired -> "On-screen triggers ready"
        }
        val publicNotification = NotificationCompat.Builder(this, NotificationChannels.PROTECTION)
            .setSmallIcon(R.drawable.ic_shield_person)
            .setContentTitle("SafeHands is active")
            .build()

        return NotificationCompat.Builder(this, NotificationChannels.PROTECTION)
            .setSmallIcon(R.drawable.ic_shield_person)
            .setContentTitle("SafeHands Protection On")
            .setContentText(wearableText)
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(openPi)
            .build()
    }

    private fun acquireWakeLock() {
        if (incidentWakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        incidentWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "safehands:incident")?.apply {
            acquire(2 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        incidentWakeLock?.let { if (it.isHeld) it.release() }
        incidentWakeLock = null
    }

    private fun stopEverything() {
        fakeCallManager.cancel()
        videoRecorder.stop()
        callCascadeManager.stop()
        locationTracker.stop()
        releaseWakeLock()
        app.container.bleManager.stopMonitoring()
        isRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        app.container.detachServiceHandler(this)
        stopEverything()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.hxh.besafe.PROTECTION_START"
        const val ACTION_STOP = "com.hxh.besafe.PROTECTION_STOP"
        const val ACTION_TRIGGER = "com.hxh.besafe.PROTECTION_TRIGGER"
        const val ACTION_RESOLVE = "com.hxh.besafe.PROTECTION_RESOLVE"
        const val ACTION_STOP_CALLS = "com.hxh.besafe.PROTECTION_STOP_CALLS"
        const val ACTION_STOP_FAKE_RINGTONE = "com.hxh.besafe.STOP_FAKE_RINGTONE"
        const val ACTION_DECLINE_FAKE_CALL = "com.hxh.besafe.DECLINE_FAKE_CALL"
        const val EXTRA_LEVEL = "extra_level"
        private const val NOTIFICATION_ID = 4001

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ProtectionService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            if (isRunning) {
                context.startService(Intent(context, ProtectionService::class.java).setAction(ACTION_STOP))
            }
        }

        fun trigger(context: Context, level: IncidentLevel) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ProtectionService::class.java)
                    .setAction(ACTION_TRIGGER)
                    .putExtra(EXTRA_LEVEL, level.code),
            )
        }

        fun resolve(context: Context) {
            if (isRunning) {
                context.startService(Intent(context, ProtectionService::class.java).setAction(ACTION_RESOLVE))
            }
        }

        fun stopCalls(context: Context) {
            if (isRunning) {
                context.startService(Intent(context, ProtectionService::class.java).setAction(ACTION_STOP_CALLS))
            }
        }

        fun stopFakeCallRingtone(context: Context) {
            if (isRunning) {
                context.startService(Intent(context, ProtectionService::class.java).setAction(ACTION_STOP_FAKE_RINGTONE))
            }
        }
    }
}
