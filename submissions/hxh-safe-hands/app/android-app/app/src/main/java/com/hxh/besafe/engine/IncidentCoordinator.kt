package com.hxh.besafe.engine

import com.hxh.besafe.data.model.IncidentLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

sealed interface TriggerSource {
    data object Screen : TriggerSource
    data object WearableBle : TriggerSource
    data object DebugSimulator : TriggerSource
}

sealed interface TriggerResult {
    data class Started(val incidentId: String, val level: IncidentLevel) : TriggerResult
    data class Upgraded(val incidentId: String, val from: IncidentLevel, val to: IncidentLevel) : TriggerResult
    data class IgnoredLowerOrEqual(val current: IncidentLevel, val requested: IncidentLevel) : TriggerResult
}

data class ActiveIncidentSnapshot(
    val incidentId: String,
    val level: IncidentLevel,
    val startedAtEpochMs: Long,
    val source: TriggerSource,
    val isRecording: Boolean = false,
    val recordingStatus: String = "Off",
    val callStatus: String = "Idle",
    val fakeCallScheduled: Boolean = false,
    val lastLat: Double? = null,
    val lastLon: Double? = null,
    val lastAccuracyM: Double? = null,
    val ackBy: List<String> = emptyList(),
    val isOffline: Boolean = false,
    val latestStatusMessage: String = "",
    val latestStatusAtMs: Long = 0L,
)

sealed interface CoordinatorState {
    data object Idle : CoordinatorState
    data class Active(val incident: ActiveIncidentSnapshot) : CoordinatorState
}

/**
 * Callback interface so core transition logic is 100% JVM unit-testable without Android services.
 */
interface IncidentActionHandler {
    fun onIncidentStarted(snapshot: ActiveIncidentSnapshot)
    fun onIncidentUpgraded(snapshot: ActiveIncidentSnapshot, from: IncidentLevel)
    fun onIncidentResolved(incidentId: String)
}

class IncidentCoordinator(
    private val handler: IncidentActionHandler,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<CoordinatorState>(CoordinatorState.Idle)
    val state: StateFlow<CoordinatorState> = _state.asStateFlow()

    suspend fun onTrigger(level: IncidentLevel, source: TriggerSource): TriggerResult = mutex.withLock {
        when (val current = _state.value) {
            is CoordinatorState.Idle -> {
                val id = idGenerator()
                val snapshot = ActiveIncidentSnapshot(
                    incidentId = id,
                    level = level,
                    startedAtEpochMs = clock(),
                    source = source,
                    fakeCallScheduled = level == IncidentLevel.WARNING,
                    isRecording = level.code >= IncidentLevel.DANGER.code,
                    recordingStatus = if (level.code >= IncidentLevel.DANGER.code) "Starting camera…" else "Off",
                    callStatus = if (level == IncidentLevel.CATASTROPHE) "Starting calls…" else "Idle",
                )
                _state.value = CoordinatorState.Active(snapshot)
                handler.onIncidentStarted(snapshot)
                TriggerResult.Started(id, level)
            }

            is CoordinatorState.Active -> {
                val currLevel = current.incident.level
                if (level.code <= currLevel.code) {
                    TriggerResult.IgnoredLowerOrEqual(currLevel, level)
                } else {
                    val upgraded = current.incident.copy(
                        level = level,
                        fakeCallScheduled = false,
                        isRecording = level.code >= IncidentLevel.DANGER.code,
                        recordingStatus = if (level.code >= IncidentLevel.DANGER.code && !current.incident.isRecording) {
                            "Starting camera…"
                        } else {
                            current.incident.recordingStatus
                        },
                        callStatus = if (level == IncidentLevel.CATASTROPHE) "Starting calls…" else current.incident.callStatus,
                    )
                    _state.value = CoordinatorState.Active(upgraded)
                    handler.onIncidentUpgraded(upgraded, currLevel)
                    TriggerResult.Upgraded(upgraded.incidentId, currLevel, level)
                }
            }
        }
    }

    suspend fun resolveCurrent(): Boolean = mutex.withLock {
        val current = _state.value as? CoordinatorState.Active ?: return@withLock false
        val id = current.incident.incidentId
        _state.value = CoordinatorState.Idle
        handler.onIncidentResolved(id)
        true
    }

    suspend fun updateActive(transform: (ActiveIncidentSnapshot) -> ActiveIncidentSnapshot) = mutex.withLock {
        val current = _state.value as? CoordinatorState.Active ?: return@withLock
        _state.value = CoordinatorState.Active(transform(current.incident))
    }

    suspend fun restore(snapshot: ActiveIncidentSnapshot) = mutex.withLock {
        if (_state.value is CoordinatorState.Idle) {
            _state.value = CoordinatorState.Active(snapshot)
        }
    }
}
