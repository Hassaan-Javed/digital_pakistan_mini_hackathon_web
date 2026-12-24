package com.hxh.besafe.data.remote

import com.hxh.besafe.data.model.AuthUser
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.LinkedUser
import com.hxh.besafe.data.model.UserStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-process reactive backend used ONLY when google-services.json is absent (local demo mode).
 * Lets both Victim and Rescuer screens sync incidents and live status chatbox messages immediately.
 */
class LocalDemoBackend {
    val demoUser = AuthUser(
        uid = "demo_victim_uid",
        email = "ayesha@safehands.demo",
        displayName = "Ayesha",
        isDemo = true,
    )

    private val _currentUser = MutableStateFlow<AuthUser?>(null)
    val currentUser: StateFlow<AuthUser?> = _currentUser.asStateFlow()

    private val _incidents = MutableStateFlow<List<Incident>>(
        listOf(
            Incident(
                id = "demo_seed_1",
                victimUid = "demo_friend_maya",
                victimName = "Maya Chen",
                victimPhone = "+923001112233",
                level = 2,
                status = Incident.STATUS_ACTIVE,
                statusMessage = "I am being followed",
                statusMessageUpdatedAtMs = System.currentTimeMillis() - 90_000L,
                rescuerUids = listOf(demoUser.uid),
                ackBy = emptyList(),
                latitude = 31.5204,
                longitude = 74.3587,
                accuracyM = 12.0,
                batteryPct = 92,
                createdAtMs = System.currentTimeMillis() - 272_000L,
                updatedAtMs = System.currentTimeMillis() - 10_000L,
                resolvedAtMs = null,
                lastAlertedLevel = 2,
            )
        )
    )
    val incidents: StateFlow<List<Incident>> = _incidents.asStateFlow()

    private val _statuses = MutableStateFlow<List<UserStatus>>(
        listOf(
            UserStatus(
                victimUid = "demo_friend_maya",
                victimName = "Maya Chen",
                message = "I am being followed",
                rescuerUids = listOf(demoUser.uid),
                updatedAtMs = System.currentTimeMillis() - 90_000L,
            )
        )
    )
    val statuses: StateFlow<List<UserStatus>> = _statuses.asStateFlow()

    private val _links = MutableStateFlow<List<LinkedUser>>(
        listOf(
            LinkedUser(
                linkId = "demo_link_1",
                victimUid = demoUser.uid,
                victimName = "Ayesha",
                rescuerUid = "demo_brother",
                rescuerName = "Hamza (Brother)",
                createdAtMs = System.currentTimeMillis() - 86_400_000L,
            ),
            LinkedUser(
                linkId = "demo_link_2",
                victimUid = "demo_friend_maya",
                victimName = "Maya Chen",
                rescuerUid = demoUser.uid,
                rescuerName = "Ayesha",
                createdAtMs = System.currentTimeMillis() - 86_400_000L,
            ),
            LinkedUser(
                linkId = "demo_link_3",
                victimUid = "demo_friend_priya",
                victimName = "Priya Nair",
                rescuerUid = demoUser.uid,
                rescuerName = "Ayesha",
                createdAtMs = System.currentTimeMillis() - 86_400_000L,
            ),
            LinkedUser(
                linkId = "demo_link_4",
                victimUid = "demo_friend_sarah",
                victimName = "Sarah Jenkins",
                rescuerUid = demoUser.uid,
                rescuerName = "Ayesha",
                createdAtMs = System.currentTimeMillis() - 86_400_000L,
            ),
        )
    )
    val links: StateFlow<List<LinkedUser>> = _links.asStateFlow()

    fun signInDemo(displayName: String = "Ayesha"): AuthUser {
        val u = demoUser.copy(displayName = displayName.ifBlank { "Ayesha" })
        _currentUser.value = u
        return u
    }

    fun signOutDemo() {
        _currentUser.value = null
    }

    fun upsertIncident(incident: Incident) {
        val list = _incidents.value.toMutableList()
        val idx = list.indexOfFirst { it.id == incident.id }
        if (idx >= 0) list[idx] = incident else list.add(0, incident)
        _incidents.value = list
    }

    fun updateIncident(id: String, transform: (Incident) -> Incident) {
        _incidents.value = _incidents.value.map { if (it.id == id) transform(it) else it }
    }

    fun setStatus(status: UserStatus, activeIncidentId: String?) {
        val list = _statuses.value.toMutableList()
        val idx = list.indexOfFirst { it.victimUid == status.victimUid }
        if (idx >= 0) list[idx] = status else list.add(0, status)
        _statuses.value = list
        if (!activeIncidentId.isNullOrBlank()) {
            updateIncident(activeIncidentId) {
                it.copy(
                    statusMessage = status.message,
                    statusMessageUpdatedAtMs = status.updatedAtMs,
                )
            }
        }
    }

    fun addDemoLink(victimName: String): LinkedUser {
        val link = LinkedUser(
            linkId = "demo_link_${System.currentTimeMillis()}",
            victimUid = "demo_victim_${System.currentTimeMillis() % 1000}",
            victimName = victimName,
            rescuerUid = demoUser.uid,
            rescuerName = demoUser.displayName,
            createdAtMs = System.currentTimeMillis(),
        )
        _links.value = _links.value + link
        return link
    }

    fun removeLink(linkId: String) {
        _links.value = _links.value.filterNot { it.linkId == linkId }
    }

    fun observeActiveForRescuer(uid: String) = _incidents.map { list ->
        list.filter { it.isActive && (uid in it.rescuerUids || it.victimUid == demoUser.uid) }
            .sortedWith(compareByDescending<Incident> { it.level }.thenByDescending { it.createdAtMs })
    }
}
