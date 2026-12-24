package com.hxh.besafe.data.remote

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.LinkedUser
import com.hxh.besafe.data.model.UserStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class IncidentRepository(
    private val context: Context,
    private val authRepository: AuthRepository,
    private val demoBackend: LocalDemoBackend,
) {
    private val isFirebase: Boolean
        get() = FirebaseAvailability.isAvailable(context) &&
            authRepository.currentUser.value?.isDemo != true &&
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null

    fun newIncidentId(): String {
        return if (isFirebase) {
            FirebaseFirestore.getInstance().collection("incidents").document().id
        } else {
            "inc_${System.currentTimeMillis()}"
        }
    }

    /**
     * Fire-and-forget write so offline emergency triggers never block on server ack.
     */
    fun createIncident(incident: Incident) {
        if (!isFirebase) {
            demoBackend.upsertIncident(incident)
            return
        }
        val db = FirebaseFirestore.getInstance()
        val data = hashMapOf<String, Any?>(
            "victimUid" to incident.victimUid,
            "victimName" to incident.victimName,
            "level" to incident.level,
            "status" to Incident.STATUS_ACTIVE,
            "statusMessage" to incident.statusMessage.take(Incident.MAX_STATUS_MESSAGE_LEN),
            "statusMessageUpdatedAt" to FieldValue.serverTimestamp(),
            "rescuerUids" to incident.rescuerUids,
            "ackBy" to emptyList<String>(),
            "location" to if (incident.latitude != null && incident.longitude != null) {
                GeoPoint(incident.latitude, incident.longitude)
            } else null,
            "accuracyM" to incident.accuracyM,
            "batteryPct" to incident.batteryPct,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "resolvedAt" to null,
        )
        if (!incident.victimPhone.isNullOrBlank()) {
            data["victimPhone"] = incident.victimPhone
        }
        db.collection("incidents").document(incident.id).set(data)
    }

    fun upgradeLevel(incidentId: String, newLevel: Int) {
        if (!isFirebase) {
            demoBackend.updateIncident(incidentId) {
                it.copy(level = maxOf(it.level, newLevel), updatedAtMs = System.currentTimeMillis())
            }
            return
        }
        FirebaseFirestore.getInstance()
            .collection("incidents")
            .document(incidentId)
            .update(
                mapOf(
                    "level" to newLevel,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
    }

    fun updateLocation(incidentId: String, lat: Double, lon: Double, accuracyM: Double, batteryPct: Int?) {
        if (!isFirebase) {
            demoBackend.updateIncident(incidentId) {
                it.copy(
                    latitude = lat,
                    longitude = lon,
                    accuracyM = accuracyM,
                    batteryPct = batteryPct ?: it.batteryPct,
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
            return
        }
        val map = mutableMapOf<String, Any>(
            "location" to GeoPoint(lat, lon),
            "accuracyM" to accuracyM,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (batteryPct != null) map["batteryPct"] = batteryPct
        FirebaseFirestore.getInstance()
            .collection("incidents")
            .document(incidentId)
            .update(map)
    }

    fun resolveIncident(incidentId: String, victimUid: String) {
        if (!isFirebase) {
            demoBackend.updateIncident(incidentId) {
                it.copy(
                    status = Incident.STATUS_RESOLVED,
                    resolvedAtMs = System.currentTimeMillis(),
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
            demoBackend.setStatus(
                UserStatus(
                    victimUid = victimUid,
                    victimName = demoBackend.demoUser.displayName,
                    message = "",
                    updatedAtMs = System.currentTimeMillis(),
                ),
                activeIncidentId = null,
            )
            return
        }
        val db = FirebaseFirestore.getInstance()
        val batch: WriteBatch = db.batch()
        batch.update(
            db.collection("incidents").document(incidentId),
            mapOf(
                "status" to Incident.STATUS_RESOLVED,
                "resolvedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        )
        batch.set(
            db.collection("userStatuses").document(victimUid),
            mapOf(
                "victimUid" to victimUid,
                "message" to "",
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
        batch.commit()
    }

    fun acknowledge(incidentId: String, rescuerUid: String) {
        if (!isFirebase) {
            demoBackend.updateIncident(incidentId) {
                if (rescuerUid in it.ackBy) it else it.copy(ackBy = it.ackBy + rescuerUid)
            }
            return
        }
        FirebaseFirestore.getInstance()
            .collection("incidents")
            .document(incidentId)
            .update("ackBy", FieldValue.arrayUnion(rescuerUid))
    }

    fun observeActiveForRescuer(rescuerUid: String): Flow<List<Incident>> {
        if (!isFirebase) return demoBackend.observeActiveForRescuer(rescuerUid)
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("incidents")
                .whereArrayContains("rescuerUids", rescuerUid)
                .whereEqualTo("status", Incident.STATUS_ACTIVE)
                .orderBy("level", Query.Direction.DESCENDING)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        trySend(snap.documents.mapNotNull { it.toIncident() })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    fun observeVictimHistory(victimUid: String): Flow<List<Incident>> {
        if (!isFirebase) {
            return demoBackend.incidents.map { list ->
                list.filter { it.victimUid == victimUid }.sortedByDescending { it.createdAtMs }
            }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("incidents")
                .whereEqualTo("victimUid", victimUid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        trySend(snap.documents.mapNotNull { it.toIncident() })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    fun observeIncident(incidentId: String): Flow<Incident?> {
        if (!isFirebase) {
            return demoBackend.incidents.map { list -> list.firstOrNull { it.id == incidentId } }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("incidents")
                .document(incidentId)
                .addSnapshotListener { snap, _ ->
                    trySend(snap?.takeIf { it.exists() }?.toIncident())
                }
            awaitClose { reg.remove() }
        }
    }

    private fun DocumentSnapshot.toIncident(): Incident? {
        val geo = getGeoPoint("location")
        @Suppress("UNCHECKED_CAST")
        val rescuerUids = (get("rescuerUids") as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val ackBy = (get("ackBy") as? List<String>) ?: emptyList()
        return Incident(
            id = id,
            victimUid = getString("victimUid").orEmpty(),
            victimName = getString("victimName").orEmpty(),
            victimPhone = getString("victimPhone"),
            level = (getLong("level") ?: 1L).toInt(),
            status = getString("status") ?: Incident.STATUS_ACTIVE,
            statusMessage = getString("statusMessage").orEmpty(),
            statusMessageUpdatedAtMs = getTimestamp(
                "statusMessageUpdatedAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDate()?.time ?: 0L,
            rescuerUids = rescuerUids,
            ackBy = ackBy,
            latitude = geo?.latitude,
            longitude = geo?.longitude,
            accuracyM = getDouble("accuracyM"),
            batteryPct = getLong("batteryPct")?.toInt(),
            createdAtMs = getTimestamp(
                "createdAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDate()?.time ?: 0L,
            updatedAtMs = getTimestamp(
                "updatedAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDate()?.time ?: 0L,
            resolvedAtMs = getTimestamp("resolvedAt")?.toDate()?.time,
            lastAlertedLevel = (getLong("lastAlertedLevel") ?: 0L).toInt(),
            hasPendingWrites = metadata.hasPendingWrites(),
        )
    }
}

class StatusRepository(
    private val context: Context,
    private val authRepository: AuthRepository,
    private val demoBackend: LocalDemoBackend,
) {
    private val isFirebase: Boolean
        get() = FirebaseAvailability.isAvailable(context) &&
            authRepository.currentUser.value?.isDemo != true &&
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null

    fun sendStatusMessage(
        victimUid: String,
        victimName: String,
        message: String,
        rescuerUids: List<String>,
        activeIncidentId: String?,
    ) {
        val clean = message.trim().take(Incident.MAX_STATUS_MESSAGE_LEN)
        if (!isFirebase) {
            demoBackend.setStatus(
                UserStatus(
                    victimUid = victimUid,
                    victimName = victimName,
                    message = clean,
                    rescuerUids = rescuerUids,
                    updatedAtMs = System.currentTimeMillis(),
                ),
                activeIncidentId = activeIncidentId,
            )
            return
        }
        val db = FirebaseFirestore.getInstance()
        val batch = db.batch()
        batch.set(
            db.collection("userStatuses").document(victimUid),
            mapOf(
                "victimUid" to victimUid,
                "victimName" to victimName,
                "message" to clean,
                "rescuerUids" to rescuerUids,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
        if (!activeIncidentId.isNullOrBlank()) {
            batch.update(
                db.collection("incidents").document(activeIncidentId),
                mapOf(
                    "statusMessage" to clean,
                    "statusMessageUpdatedAt" to FieldValue.serverTimestamp(),
                )
            )
        }
        batch.commit()
    }

    fun observeOwnStatus(victimUid: String): Flow<UserStatus?> {
        if (!isFirebase) {
            return demoBackend.statuses.map { list -> list.firstOrNull { it.victimUid == victimUid } }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("userStatuses")
                .document(victimUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        trySend(snap.toUserStatus())
                    } else {
                        trySend(null)
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    fun observeLinkedStatuses(rescuerUid: String): Flow<List<UserStatus>> {
        if (!isFirebase) {
            return demoBackend.statuses.map { list ->
                list.filter { rescuerUid in it.rescuerUids && it.message.isNotBlank() }
            }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("userStatuses")
                .whereArrayContains("rescuerUids", rescuerUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        trySend(snap.documents.mapNotNull { it.toUserStatus() }.filter { it.message.isNotBlank() })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    private fun DocumentSnapshot.toUserStatus(): UserStatus {
        @Suppress("UNCHECKED_CAST")
        val rescuerUids = (get("rescuerUids") as? List<String>) ?: emptyList()
        return UserStatus(
            victimUid = getString("victimUid") ?: id,
            victimName = getString("victimName").orEmpty(),
            message = getString("message").orEmpty(),
            rescuerUids = rescuerUids,
            updatedAtMs = getTimestamp(
                "updatedAt",
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )?.toDate()?.time ?: 0L,
            hasPendingWrites = metadata.hasPendingWrites(),
        )
    }
}

class LinkRepository(
    private val context: Context,
    private val authRepository: AuthRepository,
    private val apiClient: ApiClient,
    private val demoBackend: LocalDemoBackend,
) {
    private val isFirebase: Boolean
        get() = FirebaseAvailability.isAvailable(context) &&
            authRepository.currentUser.value?.isDemo != true &&
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null

    fun observeMyRescuers(victimUid: String): Flow<List<LinkedUser>> {
        if (!isFirebase) {
            return demoBackend.links.map { list -> list.filter { it.victimUid == victimUid } }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("links")
                .whereEqualTo("victimUid", victimUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        trySend(snap.documents.mapNotNull { it.toLinkedUser() })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    fun observePeopleIProtect(rescuerUid: String): Flow<List<LinkedUser>> {
        if (!isFirebase) {
            return demoBackend.links.map { list -> list.filter { it.rescuerUid == rescuerUid } }
        }
        return callbackFlow {
            val reg = FirebaseFirestore.getInstance()
                .collection("links")
                .whereEqualTo("rescuerUid", rescuerUid)
                .addSnapshotListener { snap, _ ->
                    if (snap != null) {
                        trySend(snap.documents.mapNotNull { it.toLinkedUser() })
                    }
                }
            awaitClose { reg.remove() }
        }
    }

    suspend fun createInviteCode(): Result<Pair<String, String>> = runCatching {
        if (!isFirebase) {
            val chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
            val code = (1..6).map { chars.random() }.joinToString("")
            return@runCatching code to "24 hours (demo)"
        }
        val resp = apiClient.postJson("/api/invites")
        if (!resp.isSuccess) {
            if (resp.code == 0) {
                error("Cannot reach ${resp.urlUsed}. Run Next.js + 'adb reverse tcp:3000 tcp:3000', or set your Web Server URL in Settings.")
            }
            error("Failed to create invite code (HTTP ${resp.code})")
        }
        val obj = JSONObject(resp.body)
        obj.getString("code") to obj.optString("expiresAt", "24 hours")
    }

    suspend fun linkWithCode(code: String): Result<String> = runCatching {
        val clean = code.trim().uppercase()
        if (clean.length != 6) error("Enter a valid 6-character code")
        if (!isFirebase) {
            val added = demoBackend.addDemoLink("Linked Contact ($clean)")
            return@runCatching added.victimName
        }
        val resp = apiClient.postJson("/api/links", JSONObject().put("code", clean))
        if (!resp.isSuccess) {
            if (resp.code == 0) {
                error("Cannot reach ${resp.urlUsed}. Set your Web Server URL in Victim Settings or run 'adb reverse tcp:3000 tcp:3000'.")
            }
            error(
                runCatching { JSONObject(resp.body).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Invalid or expired code (HTTP ${resp.code})"
            )
        }
        JSONObject(resp.body).optString("victimName", "Protected user")
    }

    fun removeRescuer(linkId: String) {
        if (!isFirebase) {
            demoBackend.removeLink(linkId)
            return
        }
        FirebaseFirestore.getInstance().collection("links").document(linkId).delete()
    }

    private fun DocumentSnapshot.toLinkedUser(): LinkedUser = LinkedUser(
        linkId = id,
        victimUid = getString("victimUid").orEmpty(),
        victimName = getString("victimName").orEmpty().ifBlank { "Protected user" },
        rescuerUid = getString("rescuerUid").orEmpty(),
        rescuerName = getString("rescuerName").orEmpty().ifBlank { "Rescuer" },
        createdAtMs = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
    )
}
