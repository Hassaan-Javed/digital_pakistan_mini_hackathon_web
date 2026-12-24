package com.hxh.besafe.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.hxh.besafe.BeSafeApp
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScannedDevice(
    val name: String,
    val mac: String,
    val rssi: Int,
)

class ManualScanner(private val context: Context) {
    private val _devices = MutableStateFlow<List<ScannedDevice>>(emptyList())
    val devices: StateFlow<List<ScannedDevice>> = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val foundMap = linkedMapOf<String, ScannedDevice>()
    private val stopRunnable = Runnable { stopScan() }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val mac = device.address ?: return
            val name = runCatching { device.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: result.scanRecord?.deviceName
                ?: "SafeHands ESP32"
            foundMap[mac] = ScannedDevice(name = name, mac = mac, rssi = result.rssi)
            _devices.value = foundMap.values.sortedByDescending { it.rssi }
        }

        override fun onScanFailed(errorCode: Int) {
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(timeoutMs: Long = 15_000L): Boolean {
        if (!Permissions.hasBluetoothScan(context)) return false
        val scanner = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter?.bluetoothLeScanner ?: return false

        foundMap.clear()
        _devices.value = emptyList()
        _isScanning.value = true

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(EspProtocol.SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        runCatching { scanner.startScan(listOf(filter), settings, scanCallback) }
            .onFailure {
                _isScanning.value = false
                return false
            }

        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, timeoutMs)
        return true
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        handler.removeCallbacks(stopRunnable)
        if (!_isScanning.value) return
        _isScanning.value = false
        val scanner = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter?.bluetoothLeScanner
        runCatching { scanner?.stopScan(scanCallback) }
    }
}

class CompanionPairing(private val context: Context) {
    private val cdm: CompanionDeviceManager?
        get() = context.getSystemService(Context.COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager

    fun associate(
        onChooserReady: (IntentSender) -> Unit,
        onError: (String) -> Unit,
    ) {
        val manager = cdm ?: run {
            onError("Companion pairing not available on this device")
            return
        }
        val scanFilter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(EspProtocol.SERVICE_UUID))
            .build()
        val deviceFilter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(scanFilter)
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(deviceFilter)
            .setSingleDevice(false)
            .build()

        val callback = object : CompanionDeviceManager.Callback() {
            @Deprecated("Deprecated in API 33")
            override fun onDeviceFound(chooserLauncher: IntentSender) {
                onChooserReady(chooserLauncher)
            }

            override fun onAssociationPending(intentSender: IntentSender) {
                onChooserReady(intentSender)
            }

            override fun onFailure(error: CharSequence?) {
                onError(error?.toString() ?: "No SafeHands wearable found")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.associate(request, ContextCompat.getMainExecutor(context), callback)
        } else {
            manager.associate(request, callback, Handler(Looper.getMainLooper()))
        }
    }

    @SuppressLint("MissingPermission")
    fun extractAssociation(data: Intent?): Triple<String, String, Int>? {
        if (data == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val info = data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
            val ble = info?.associatedDevice?.bleDevice ?: return null
            val mac = ble.device?.address ?: return null
            val name = runCatching { ble.device?.name }.getOrNull() ?: "SafeHands ESP32"
            Triple(mac, name, info.id)
        } else {
            @Suppress("DEPRECATION")
            val result = data.getParcelableExtra<ScanResult>(CompanionDeviceManager.EXTRA_DEVICE) ?: return null
            val mac = result.device?.address ?: return null
            val name = runCatching { result.device?.name }.getOrNull()
                ?: result.scanRecord?.deviceName ?: "SafeHands ESP32"
            Triple(mac, name, -1)
        }
    }

    fun startObservingPresence(mac: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mac.isNotBlank()) {
            runCatching { cdm?.startObservingDevicePresence(mac) }
        }
    }
}

class WearablePresenceService : CompanionDeviceService() {
    override fun onDeviceAppeared(address: String) {
        val app = application as? BeSafeApp ?: return
        app.container.bleManager.connect(address, "SafeHands ESP32", autoConnect = true)
    }

    override fun onDeviceDisappeared(address: String) {
        // BleManager handles disconnect status and reconnect backoff.
    }
}
