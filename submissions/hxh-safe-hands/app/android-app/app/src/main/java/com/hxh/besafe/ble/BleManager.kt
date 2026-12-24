package com.hxh.besafe.ble

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hxh.besafe.R
import com.hxh.besafe.data.local.PairedDeviceStore
import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.util.NotificationChannels
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface BleState {
    data object Unpaired : BleState
    data object BluetoothOff : BleState
    data class Disconnected(val deviceName: String, val mac: String) : BleState
    data class Connecting(val deviceName: String, val mac: String) : BleState
    data class Connected(
        val deviceName: String,
        val mac: String,
        val batteryPct: Int? = null,
    ) : BleState
}

data class WearableButtonEvent(
    val level: IncidentLevel,
    val seq: Int,
    val isSimulated: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
)

class BleManager(
    private val context: Context,
    private val pairedStore: PairedDeviceStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gattQueue = GattQueue(scope)
    private val deduplicator = EspProtocol.FrameDeduplicator()

    private val _state = MutableStateFlow<BleState>(BleState.Unpaired)
    val state: StateFlow<BleState> = _state.asStateFlow()

    private val _buttonEvents = MutableSharedFlow<WearableButtonEvent>(extraBufferCapacity = 8)
    val buttonEvents: SharedFlow<WearableButtonEvent> = _buttonEvents.asSharedFlow()

    private val _lastTestPress = MutableStateFlow<WearableButtonEvent?>(null)
    val lastTestPress: StateFlow<WearableButtonEvent?> = _lastTestPress.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var controlChar: BluetoothGattCharacteristic? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var activeProtectionMode = false
    private var btReceiverRegistered = false

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                    closeGatt()
                    _state.value = BleState.BluetoothOff
                }
                BluetoothAdapter.STATE_ON -> {
                    scope.launch { connectSavedIfAny(autoConnect = true) }
                }
            }
        }
    }

    fun startMonitoring(protectionMode: Boolean = true) {
        activeProtectionMode = protectionMode
        if (!btReceiverRegistered) {
            runCatching {
                context.registerReceiver(btStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
                btReceiverRegistered = true
            }
        }
        scope.launch { connectSavedIfAny(autoConnect = false) }
    }

    fun stopMonitoring() {
        activeProtectionMode = false
        reconnectJob?.cancel()
        reconnectJob = null
        closeGatt()
        if (btReceiverRegistered) {
            runCatching { context.unregisterReceiver(btStateReceiver) }
            btReceiverRegistered = false
        }
    }

    suspend fun connectSavedIfAny(autoConnect: Boolean = false) {
        val paired = pairedStore.pairedDevice.first()
        if (!paired.isPaired) {
            _state.value = BleState.Unpaired
            return
        }
        val curr = _state.value
        // Don't tear down an already connected or connecting GATT session for the same device.
        if ((curr is BleState.Connected && curr.mac == paired.macAddress) ||
            (curr is BleState.Connecting && curr.mac == paired.macAddress)
        ) {
            return
        }
        connect(paired.macAddress, paired.name.ifBlank { "SafeHands ESP32" }, autoConnect)
    }

    @SuppressLint("MissingPermission")
    fun connect(mac: String, deviceName: String, autoConnect: Boolean = false) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = BleState.BluetoothOff
            return
        }
        if (!Permissions.hasBluetoothConnect(context)) {
            _state.value = BleState.Disconnected(deviceName, mac)
            return
        }
        reconnectJob?.cancel()
        closeGatt()

        val device = runCatching { adapter.getRemoteDevice(mac) }.getOrNull() ?: return
        _state.value = BleState.Connecting(deviceName, mac)

        val callback = createGattCallback(deviceName, mac)
        gatt = device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun sendControlCommand(cmd: Byte) {
        val g = gatt ?: return
        val ch = controlChar ?: return
        if (!Permissions.hasBluetoothConnect(context)) return
        gattQueue.enqueue {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, byteArrayOf(cmd), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                    android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                ch.value = byteArrayOf(cmd)
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
        }
    }

    fun simulateButtonEvent(level: IncidentLevel) {
        val event = WearableButtonEvent(level = level, seq = (System.currentTimeMillis() % 255).toInt(), isSimulated = true)
        _lastTestPress.value = event
        _buttonEvents.tryEmit(event)
    }

    fun simulateConnection(connected: Boolean) {
        _state.value = if (connected) {
            BleState.Connected("SafeHands-DEMO", "AA:BB:CC:DD:EE:FF", batteryPct = 88)
        } else {
            BleState.Disconnected("SafeHands-DEMO", "AA:BB:CC:DD:EE:FF")
        }
    }

    @SuppressLint("MissingPermission")
    private fun createGattCallback(deviceName: String, mac: String): BluetoothGattCallback =
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                    val wasConnected = _state.value is BleState.Connected
                    gattQueue.clear()
                    controlChar = null
                    runCatching { g.close() }
                    if (gatt === g) gatt = null
                    _state.value = BleState.Disconnected(deviceName, mac)
                    if (wasConnected && activeProtectionMode) {
                        postDisconnectNotification(deviceName)
                    }
                    // Status 133: wait 1 s before backoff reconnect.
                    scheduleReconnect(mac, deviceName, extraDelayMs = if (status == 133) 1_000L else 0L)
                    return
                }

                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    reconnectAttempt = 0
                    cancelDisconnectNotification()
                    runCatching { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) }
                    _state.value = BleState.Connected(deviceName, mac, null)
                    gattQueue.enqueue { g.discoverServices() }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                gattQueue.onOperationComplete(status == BluetoothGatt.GATT_SUCCESS)
                if (status != BluetoothGatt.GATT_SUCCESS) return

                val service = g.getService(EspProtocol.SERVICE_UUID) ?: return
                controlChar = service.getCharacteristic(EspProtocol.CONTROL_CHAR_UUID)
                val buttonChar = service.getCharacteristic(EspProtocol.BUTTON_CHAR_UUID)
                if (buttonChar != null) {
                    gattQueue.enqueue { enableNotify(g, buttonChar) }
                }

                val batteryChar = g.getService(EspProtocol.BATTERY_SERVICE_UUID)
                    ?.getCharacteristic(EspProtocol.BATTERY_LEVEL_CHAR_UUID)
                if (batteryChar != null) {
                    gattQueue.enqueue { g.readCharacteristic(batteryChar) }
                }

                if (controlChar != null) {
                    sendControlCommand(EspProtocol.CMD_OFF)
                }
            }

            override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                gattQueue.onOperationComplete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                gattQueue.onOperationComplete(status == BluetoothGatt.GATT_SUCCESS)
            }

            // API 33+ callback
            override fun onCharacteristicRead(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) {
                gattQueue.onOperationComplete(status == BluetoothGatt.GATT_SUCCESS)
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == EspProtocol.BATTERY_LEVEL_CHAR_UUID) {
                    updateBattery(value)
                }
            }

            // API 30-32 callback
            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicRead(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                gattQueue.onOperationComplete(status == BluetoothGatt.GATT_SUCCESS)
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == EspProtocol.BATTERY_LEVEL_CHAR_UUID) {
                    @Suppress("DEPRECATION")
                    updateBattery(characteristic.value)
                }
            }

            // API 33+ callback
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handleNotification(characteristic.uuid, value)
            }

            // API 30-32 callback
            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) {
                @Suppress("DEPRECATION")
                handleNotification(characteristic.uuid, characteristic.value)
            }
        }

    @SuppressLint("MissingPermission")
    private fun enableNotify(g: BluetoothGatt, ch: BluetoothGattCharacteristic): Boolean {
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(EspProtocol.CCCD_UUID) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(cccd)
        }
    }

    private fun handleNotification(uuid: java.util.UUID, bytes: ByteArray?) {
        if (uuid == EspProtocol.BATTERY_LEVEL_CHAR_UUID) {
            updateBattery(bytes)
            return
        }
        if (uuid != EspProtocol.BUTTON_CHAR_UUID) return
        val frame = EspProtocol.parseButtonPayload(bytes) ?: return
        val now = System.currentTimeMillis()
        if (!deduplicator.accept(frame, now)) return

        val event = WearableButtonEvent(level = frame.level, seq = frame.sequence, timestampMs = now)
        _lastTestPress.value = event
        _buttonEvents.tryEmit(event)
        sendControlCommand(EspProtocol.CMD_CONFIRM)
    }

    private fun updateBattery(bytes: ByteArray?) {
        val pct = bytes?.firstOrNull()?.toInt()?.and(0xFF)?.coerceIn(0, 100) ?: return
        val curr = _state.value
        if (curr is BleState.Connected) {
            _state.value = curr.copy(batteryPct = pct)
        }
    }

    private fun scheduleReconnect(mac: String, name: String, extraDelayMs: Long = 0L) {
        if (!activeProtectionMode) return
        reconnectJob?.cancel()
        val delayMs = minOf(30_000L, 2_000L shl minOf(reconnectAttempt, 4)) + extraDelayMs
        reconnectAttempt += 1
        reconnectJob = scope.launch {
            delay(delayMs)
            if (activeProtectionMode) {
                connect(mac, name, autoConnect = true)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        gattQueue.clear()
        controlChar = null
        val old = gatt
        gatt = null
        runCatching { old?.disconnect() }
        runCatching { old?.close() }
    }

    private fun postDisconnectNotification(deviceName: String) {
        if (!Permissions.hasNotifications(context)) return
        val notification = NotificationCompat.Builder(context, NotificationChannels.WEARABLE)
            .setSmallIcon(R.drawable.ic_bluetooth_disabled)
            .setContentTitle("Wearable disconnected")
            .setContentText("$deviceName disconnected — reconnecting automatically")
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)?.notify(DISCONNECT_NOTIFICATION_ID, notification)
    }

    private fun cancelDisconnectNotification() {
        context.getSystemService(NotificationManager::class.java)?.cancel(DISCONNECT_NOTIFICATION_ID)
    }

    companion object {
        const val DISCONNECT_NOTIFICATION_ID = 4401
    }
}
