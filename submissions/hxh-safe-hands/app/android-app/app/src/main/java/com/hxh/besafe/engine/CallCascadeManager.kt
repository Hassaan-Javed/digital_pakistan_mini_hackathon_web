package com.hxh.besafe.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.hxh.besafe.data.model.Contact
import com.hxh.besafe.util.Permissions
import com.hxh.besafe.util.PhoneUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class CallCascadeManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val hasRescuerAck: () -> Boolean,
    private val onStatus: (String) -> Unit,
) {
    private var cascadeJob: Job? = null
    @Volatile private var cancelled = false

    fun start(contacts: List<Contact>) {
        if (cascadeJob?.isActive == true) return
        val safeContacts = contacts.filter { !PhoneUtils.isBlockedEmergencyNumber(it.phone, context) }
        if (safeContacts.isEmpty()) {
            onStatus("No safe emergency contacts configured")
            return
        }
        cancelled = false
        cascadeJob = scope.launch(Dispatchers.IO) {
            val engine = CascadeDecisionEngine(safeContacts, maxRounds = 2)
            var lastDuration: Long? = null
            while (true) {
                val step = engine.nextStep(
                    lastCallDurationSec = lastDuration,
                    hasRescuerAck = hasRescuerAck(),
                    isCancelled = cancelled,
                )
                when (step) {
                    is CascadeStep.Dial -> {
                        if (!Permissions.hasPhonePermissions(context)) {
                            onStatus("Phone/Call Log permission missing — tap to call ${step.contact.name}")
                            return@launch
                        }
                        onStatus("Calling ${step.contact.name} (round ${step.round})…")
                        val dialTimeMs = System.currentTimeMillis()
                        val placed = placeCall(step.contact.phone)
                        if (!placed) {
                            onStatus("Call blocked by OS — open screen to call ${step.contact.name}")
                            return@launch
                        }
                        waitForCallEnd()
                        // Wait ~1.5 s so Android commits the outgoing row to CallLog.
                        delay(1_500L)
                        lastDuration = queryLatestOutgoingDuration(step.contact.phone, dialTimeMs)
                    }
                    CascadeStep.StopAnswered -> {
                        onStatus("Contact answered call")
                        return@launch
                    }
                    CascadeStep.StopAcknowledged -> {
                        onStatus("Stopped — rescuer responded")
                        return@launch
                    }
                    CascadeStep.StopCancelled -> {
                        onStatus("Call cascade stopped")
                        return@launch
                    }
                    CascadeStep.StopExhausted -> {
                        onStatus("All contacts tried (2 rounds)")
                        return@launch
                    }
                }
            }
        }
    }

    fun stop() {
        cancelled = true
        cascadeJob?.cancel()
        cascadeJob = null
    }

    @SuppressLint("MissingPermission")
    private fun placeCall(number: String): Boolean {
        val uri = Uri.fromParts("tel", number, null)
        return runCatching {
            val tm = context.getSystemService(TelecomManager::class.java)
            if (tm != null) {
                tm.placeCall(uri, Bundle())
                true
            } else {
                val intent = Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }
        }.getOrElse {
            runCatching {
                val intent = Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    private suspend fun waitForCallEnd() {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        val completed = CompletableDeferred<Unit>()
        var sawOffhook = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) sawOffhook = true
                    if (sawOffhook && state == TelephonyManager.CALL_STATE_IDLE) {
                        completed.complete(Unit)
                    }
                }
            }
            tm.registerTelephonyCallback(ContextCompat.getMainExecutor(context), cb)
            withTimeoutOrNull(90_000L) { completed.await() }
            tm.unregisterTelephonyCallback(cb)
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) sawOffhook = true
                    if (sawOffhook && state == TelephonyManager.CALL_STATE_IDLE) {
                        completed.complete(Unit)
                    }
                }
            }
            @Suppress("DEPRECATION")
            tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            withTimeoutOrNull(90_000L) { completed.await() }
            @Suppress("DEPRECATION")
            tm.listen(listener, PhoneStateListener.LISTEN_NONE)
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryLatestOutgoingDuration(number: String, sinceEpochMs: Long): Long {
        val normalizedTarget = number.filter { it.isDigit() }.takeLast(9)
        return runCatching {
            val projection = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DURATION, CallLog.Calls.DATE)
            val selection = "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} >= ?"
            val args = arrayOf(CallLog.Calls.OUTGOING_TYPE.toString(), sinceEpochMs.toString())
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                args,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val loggedNum = cursor.getString(0)?.filter { it.isDigit() }?.takeLast(9) ?: ""
                    if (normalizedTarget.isEmpty() || loggedNum == normalizedTarget) {
                        return@use cursor.getLong(1)
                    }
                }
                0L
            } ?: 0L
        }.getOrDefault(0L)
    }
}
