package com.nx.uplink.ble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.nx.uplink.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared reactive state bridge between UplinkConnectionService (background BLE)
 * and Jetpack Compose UI.
 */
object UplinkRepository {

    private var store: DeviceStore? = null
    private var appContext: Context? = null

    @Volatile
    internal var commandDispatcher: ((String) -> Boolean)? = null

    @Volatile
    internal var uiVisibilityListener: ((Boolean) -> Unit)? = null

    private val _savedDevices = MutableStateFlow<List<SavedDevice>>(emptyList())
    val savedDevices: StateFlow<List<SavedDevice>> = _savedDevices.asStateFlow()

    private val _activeDeviceAddress = MutableStateFlow<String?>(null)
    val activeDeviceAddress: StateFlow<String?> = _activeDeviceAddress.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _connectedAddress = MutableStateFlow<String?>(null)
    val connectedAddress: StateFlow<String?> = _connectedAddress.asStateFlow()

    private val _rssi = MutableStateFlow<Int?>(null)
    val rssi: StateFlow<Int?> = _rssi.asStateFlow()

    private val _deviceInfo = MutableStateFlow<DeviceInfo?>(null)
    val deviceInfo: StateFlow<DeviceInfo?> = _deviceInfo.asStateFlow()

    private val _telemetry = MutableStateFlow<TelemetrySnapshot?>(null)
    val telemetry: StateFlow<TelemetrySnapshot?> = _telemetry.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanResults = MutableStateFlow<List<ScannedNxDevice>>(emptyList())
    val scanResults: StateFlow<List<ScannedNxDevice>> = _scanResults.asStateFlow()

    private val _lastStatusMessage = MutableStateFlow<String?>(null)
    val lastStatusMessage: StateFlow<String?> = _lastStatusMessage.asStateFlow()

    private val _isUiForeground = MutableStateFlow(false)
    val isUiForeground: StateFlow<Boolean> = _isUiForeground.asStateFlow()

    private val _rtcLastSyncedMs = MutableStateFlow<Long?>(null)
    val rtcLastSyncedMs: StateFlow<Long?> = _rtcLastSyncedMs.asStateFlow()

    fun init(context: Context) {
        if (store == null) {
            appContext = context.applicationContext
            store = DeviceStore(context.applicationContext)
            _savedDevices.value = store!!.loadDevices()
            _activeDeviceAddress.value = store!!.getActiveAddress()
        }
    }

    fun hasBlePermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermissions(): Array<String> {
        return buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    fun getActiveDevice(): SavedDevice? {
        val addr = _activeDeviceAddress.value ?: return null
        return _savedDevices.value.firstOrNull { it.address.equals(addr, ignoreCase = true) }
    }

    fun connect(
        context: Context,
        address: String,
        name: String,
        deviceType: NxDeviceType = NxDeviceType.fromName(name),
        autoConnect: Boolean = false
    ) {
        init(context)
        if (!hasBlePermissions(context)) {
            _lastStatusMessage.value = "Bluetooth permissions required"
            return
        }
        val device = SavedDevice(
            address = address,
            name = name.ifBlank { "NX-ISD" },
            deviceType = deviceType,
            lastConnectedMs = System.currentTimeMillis(),
            autoReconnect = true
        )
        _savedDevices.value = store!!.upsertDevice(device)
        store!!.setActiveAddress(address)
        _activeDeviceAddress.value = address

        val intent = Intent(context, UplinkConnectionService::class.java).apply {
            action = UplinkConnectionService.ACTION_CONNECT
            putExtra(UplinkConnectionService.EXTRA_ADDRESS, address)
            putExtra(UplinkConnectionService.EXTRA_NAME, device.name)
            putExtra(UplinkConnectionService.EXTRA_AUTO_CONNECT, autoConnect)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun resumeLastDeviceIfSaved(context: Context) {
        init(context)
        if (!hasBlePermissions(context) || !isBluetoothEnabled(context)) return
        if (_connectionState.value == ConnectionState.CONNECTED ||
            _connectionState.value == ConnectionState.CONNECTING ||
            _connectionState.value == ConnectionState.RECONNECTING
        ) {
            return
        }
        val activeAddr = store?.getActiveAddress() ?: return
        val saved = _savedDevices.value.firstOrNull { it.address.equals(activeAddr, ignoreCase = true) } ?: return
        if (!saved.autoReconnect) return

        val intent = Intent(context, UplinkConnectionService::class.java).apply {
            action = UplinkConnectionService.ACTION_CONNECT
            putExtra(UplinkConnectionService.EXTRA_ADDRESS, saved.address)
            putExtra(UplinkConnectionService.EXTRA_NAME, saved.name)
            putExtra(UplinkConnectionService.EXTRA_AUTO_CONNECT, true)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (_: Exception) {
            // Android 15+ may defer background FGS start until activity foreground
        }
    }

    fun disconnect(context: Context) {
        init(context)
        val intent = Intent(context, UplinkConnectionService::class.java).apply {
            action = UplinkConnectionService.ACTION_DISCONNECT
        }
        context.startService(intent)
    }

    fun forgetDevice(context: Context, address: String) {
        init(context)
        if (_connectedAddress.value?.equals(address, ignoreCase = true) == true ||
            _activeDeviceAddress.value?.equals(address, ignoreCase = true) == true
        ) {
            disconnect(context)
            _deviceInfo.value = null
            _telemetry.value = null
            _rssi.value = null
        }
        _savedDevices.value = store!!.removeDevice(address)
        _activeDeviceAddress.value = store!!.getActiveAddress()
    }

    fun registerPcbCode(context: Context, address: String, rawCode: String?) {
        init(context)
        _savedDevices.value = store!!.updatePcbCode(address, rawCode)
    }

    fun startScan(context: Context) {
        init(context)
        if (!hasBlePermissions(context)) {
            _lastStatusMessage.value = "Grant Bluetooth permissions to scan"
            return
        }
        if (!isBluetoothEnabled(context)) {
            _lastStatusMessage.value = "Turn on Bluetooth to scan for NX devices"
            return
        }
        _scanResults.value = emptyList()
        val intent = Intent(context, UplinkConnectionService::class.java).apply {
            action = UplinkConnectionService.ACTION_START_SCAN
        }
        context.startService(intent)
    }

    fun stopScan(context: Context) {
        val intent = Intent(context, UplinkConnectionService::class.java).apply {
            action = UplinkConnectionService.ACTION_STOP_SCAN
        }
        context.startService(intent)
    }

    fun sendCommand(command: String): Boolean {
        return commandDispatcher?.invoke(command) ?: false
    }

    fun syncRtcNow(): Boolean = sendCommand(UplinkProtocol.cmdRtcSyncNow())

    fun refreshNow() {
        sendCommand(UplinkProtocol.cmdSysInfo())
        sendCommand(UplinkProtocol.cmdSysSensors())
    }

    fun setUiForeground(foreground: Boolean) {
        _isUiForeground.value = foreground
        uiVisibilityListener?.invoke(foreground)
    }

    // --- Internal state mutators called by UplinkConnectionService ---

    internal fun onConnectionStateChanged(state: ConnectionState, address: String?) {
        _connectionState.value = state
        _connectedAddress.value = if (state == ConnectionState.CONNECTED) address else null
        if (state == ConnectionState.DISCONNECTED) {
            _rssi.value = null
        }
    }

    internal fun onRssiUpdated(rssi: Int) {
        _rssi.value = rssi
    }

    internal fun onScanningChanged(scanning: Boolean) {
        _isScanning.value = scanning
    }

    internal fun onDeviceScanned(device: ScannedNxDevice) {
        _scanResults.update { list ->
            val mutable = list.toMutableList()
            val idx = mutable.indexOfFirst { it.address.equals(device.address, ignoreCase = true) }
            if (idx >= 0) {
                mutable[idx] = device
            } else {
                mutable.add(device)
            }
            mutable.sortedByDescending { it.rssi }
        }
    }

    internal fun onPacketReceived(address: String, packet: UplinkPacket) {
        when (packet) {
            is UplinkPacket.Info -> {
                _deviceInfo.value = packet.info
                val existing = _savedDevices.value.firstOrNull { it.address.equals(address, ignoreCase = true) }
                if (existing != null && store != null) {
                    val updated = existing.copy(
                        deviceId = packet.info.deviceId.ifBlank { existing.deviceId },
                        hwRev = packet.info.hwRev,
                        fwVersion = packet.info.fwVersion,
                        storageName = packet.info.storage,
                        lastConnectedMs = System.currentTimeMillis()
                    )
                    _savedDevices.value = store!!.upsertDevice(updated)
                }
            }

            is UplinkPacket.Telemetry -> {
                _telemetry.value = packet.snapshot
            }

            is UplinkPacket.RtcSynced -> {
                if (packet.synced) {
                    _rtcLastSyncedMs.value = System.currentTimeMillis()
                    _lastStatusMessage.value = "RTC synced (${packet.rtcTime})"
                } else {
                    _lastStatusMessage.value = "RTC not ready on device"
                }
            }

            is UplinkPacket.Pong -> {
                _lastStatusMessage.value = "Link alive"
            }

            is UplinkPacket.Ack -> {
                // Keep UI quiet on routine ACKs unless useful
            }
        }
    }

    internal fun postStatusMessage(msg: String?) {
        _lastStatusMessage.value = msg
    }
}
