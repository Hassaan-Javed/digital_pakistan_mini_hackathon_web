package com.hxh.besafe.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android BLE allows only one outstanding GATT operation at a time.
 * This queue serializes discover, CCCD writes, reads, and control writes with a 5 s timeout.
 */
class GattQueue(scope: CoroutineScope) {
    private data class Op(
        val action: () -> Boolean,
        val done: CompletableDeferred<Boolean>,
    )

    private val channel = Channel<Op>(capacity = Channel.UNLIMITED)
    @Volatile private var currentDone: CompletableDeferred<Boolean>? = null

    init {
        scope.launch {
            for (op in channel) {
                currentDone = op.done
                val initiated = runCatching { op.action() }.getOrDefault(false)
                if (!initiated) {
                    op.done.complete(false)
                } else {
                    withTimeoutOrNull(OPERATION_TIMEOUT_MS) { op.done.await() }
                        ?: op.done.complete(false)
                }
                if (currentDone === op.done) {
                    currentDone = null
                }
            }
        }
    }

    fun enqueue(action: () -> Boolean) {
        channel.trySend(Op(action, CompletableDeferred()))
    }

    fun onOperationComplete(success: Boolean = true) {
        currentDone?.complete(success)
    }

    fun clear() {
        currentDone?.complete(false)
        currentDone = null
        while (channel.tryReceive().isSuccess) {
            // drain queued operations
        }
    }

    companion object {
        private const val OPERATION_TIMEOUT_MS = 5_000L
    }
}
