package com.hxh.besafe.data.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.data.remote.FirebaseAvailability
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Retries POST /api/alerts once the Firestore incident document has reached the server.
 * Handles offline-created incidents cleanly (404 / 5xx -> exponential backoff retry).
 */
class AlertSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val incidentId = inputData.getString(KEY_INCIDENT_ID) ?: return Result.failure()
        if (!FirebaseAvailability.isAvailable(applicationContext)) {
            return Result.success()
        }

        val existsOnServer = runCatching {
            val snap = FirebaseFirestore.getInstance()
                .collection("incidents")
                .document(incidentId)
                .get(Source.SERVER)
                .await()
            snap.exists()
        }.getOrDefault(false)

        if (!existsOnServer) {
            return Result.retry()
        }

        val app = applicationContext as? BeSafeApp ?: return Result.failure()
        val resp = app.container.apiClient.postJson(
            "/api/alerts",
            JSONObject().put("incidentId", incidentId)
        )
        return when {
            resp.isSuccess -> Result.success()
            resp.code == 403 -> Result.failure()
            else -> Result.retry() // 0 (network), 404 (not replicated yet), 429, 5xx
        }
    }

    companion object {
        private const val KEY_INCIDENT_ID = "incident_id"
        private const val KEY_LEVEL = "level"

        fun enqueue(context: Context, incidentId: String, level: Int) {
            if (!FirebaseAvailability.isAvailable(context)) return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<AlertSyncWorker>()
                .setInputData(workDataOf(KEY_INCIDENT_ID to incidentId, KEY_LEVEL to level))
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "alert_sync_$incidentId",
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
