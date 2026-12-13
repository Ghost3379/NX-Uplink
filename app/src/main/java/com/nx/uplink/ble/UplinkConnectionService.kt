package com.nx.uplink.ble

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.nx.uplink.MainActivity
import com.nx.uplink.R
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.data.NxDeviceType
import com.nx.uplink.data.ScannedNxDevice
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque

/**
 * Persistent foreground BLE service that owns GATT connection lifecycle,
 * serialized GATT writes, MTU-framed RX reassembly, auto-reconnect, and
 * foreground/background power scaling.
 */
@SuppressLint("MissingPermission")
class UplinkConnectionService : Service() {

    companion object {
        private const val TAG = "NX-UplinkBLE"
        private const val CHANNEL_ID = "nx_uplink_link_channel"
        private const val NOTIFICATION_ID = 3379

        const val ACTION_CONNECT = "com.nx.uplink.action.CONNECT"
        const val ACTION_DISCONNECT = "com.nx.uplink.action.DISCONNECT"
        const val ACTION_START_SCAN = "com.nx.uplink.action.START_SCAN"
        const val ACTION_STOP_SCAN = "com.nx.uplink.action.STOP_SCAN"

        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_AUTO_CONNECT = "extra_auto_connect"

        private const val SCAN_TIMEOUT_MS = 12_000L
        private const val RECONNECT_DELAY_MS = 2_000L
        private const val BG_KEEPALIVE_INTERVAL_MS = 45_000L
        private const val FG_RSSI_INTERVAL_MS = 5_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var bluetoothManager: BluetoothManager? = null
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bleScanner: BluetoothLeScanner? = null

    private var activeGatt: BluetoothGatt? = null
    private var telemetryChar: BluetoothGattCharacteristic? = null
    private var commandChar: BluetoothGattCharacteristic? = null

    private var targetAddress: String? = null
    private var targetName: String = "NX-ISD"
    private var shouldStayConnected: Boolean = false
    private var isForegroundStarted: Boolean = false
    private var isScanning: Boolean = false

    // Serialized GATT write queue
    private val writeQueue: ArrayDeque<ByteArray> = ArrayDeque()
    private var writeInFlight: Boolean = false

    // Line-buffered BLE RX reassembly
    private val rxLineBuffer = StringBuilder()

    private val stopScanRunnable = Runnable { stopBleScan() }

    private val reconnectRunnable = Runnable {
        if (shouldStayConnected && targetAddress != null) {
            connectInternal(targetAddress!!, autoConnect = true)
        }
    }

    private val keepaliveRunnable = object : Runnable {
        override fun run() {
            if (activeGatt != null && UplinkRepository.connectionState.value == ConnectionState.CONNECTED) {
                if (UplinkRepository.isUiForeground.value) {
                    activeGatt?.readRemoteRssi()
                    handler.postDelayed(this, FG_RSSI_INTERVAL_MS)
                } else {
                    // Gentle low-power background battery/link check
                    enqueueCommand(UplinkProtocol.cmdSysSensors())
                    handler.postDelayed(this, BG_KEEPALIVE_INTERVAL_MS)
                }
            }
        }
    }

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            when (state) {
                BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                    stopBleScan()
                    closeGatt()
                    if (shouldStayConnected) {
                        UplinkRepository.onConnectionStateChanged(ConnectionState.RECONNECTING, null)
                        updateNotification("Bluetooth off • waiting to reconnect")
                    }
                }
                BluetoothAdapter.STATE_ON -> {
                    if (shouldStayConnected && targetAddress != null) {
                        UplinkRepository.onConnectionStateChanged(ConnectionState.RECONNECTING, null)
                        updateNotification("Reconnecting to $targetName…")
                        scheduleReconnect(1000L)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        UplinkRepository.init(this)
        bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = bluetoothManager?.adapter
        createNotificationChannel()
        registerReceiver(bluetoothStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))

        UplinkRepository.commandDispatcher = { cmd -> enqueueCommand(cmd) }
        UplinkRepository.uiVisibilityListener = { isFg -> onUiVisibilityChanged(isFg) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                val name = intent.getStringExtra(EXTRA_NAME) ?: "NX-ISD"
                val autoConnect = intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false)
                if (!address.isNullOrBlank()) {
                    targetAddress = address
                    targetName = name
                    shouldStayConnected = true
                    ensureForeground("Connecting to $targetName…")
                    stopBleScan()
                    connectInternal(address, autoConnect = autoConnect)
                }
            }

            ACTION_DISCONNECT -> {
                shouldStayConnected = false
                targetAddress = null
                handler.removeCallbacks(reconnectRunnable)
                handler.removeCallbacks(keepaliveRunnable)
                stopBleScan()
                closeGatt()
                UplinkRepository.onConnectionStateChanged(ConnectionState.DISCONNECTED, null)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_SCAN -> {
                startBleScan()
            }

            ACTION_STOP_SCAN -> {
                stopBleScan()
            }

            null -> {
                // Service restarted by OS (START_STICKY): resume saved active device if autoReconnect enabled
                val saved = UplinkRepository.getActiveDevice()
                if (saved != null && saved.autoReconnect && UplinkRepository.hasBlePermissions(this)) {
                    targetAddress = saved.address
                    targetName = saved.name
                    shouldStayConnected = true
                    ensureForeground("Reconnecting to $targetName…")
                    connectInternal(saved.address, autoConnect = true)
                } else {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return if (shouldStayConnected) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        UplinkRepository.commandDispatcher = null
        UplinkRepository.uiVisibilityListener = null
        handler.removeCallbacksAndMessages(null)
        stopBleScan()
        closeGatt()
        try {
            unregisterReceiver(bluetoothStateReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    // ==================== FOREGROUND NOTIFICATION ====================

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NX-Uplink Device Connection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps your NX hardware linked in the background"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, UplinkConnectionService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(targetName)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, "Disconnect", disconnectPending)
            .build()
    }

    private fun ensureForeground(statusText: String) {
        val notification = buildNotification(statusText)
        if (!isForegroundStarted) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isForegroundStarted = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start foreground service: ${e.message}")
            }
        } else {
            updateNotification(statusText)
        }
    }

    private fun updateNotification(statusText: String) {
        if (!isForegroundStarted) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun stopForegroundCompat() {
        if (!isForegroundStarted) return
        isForegroundStarted = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    // ==================== BLE SCANNING ====================

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "BLE scan failed with code $errorCode")
            isScanning = false
            UplinkRepository.onScanningChanged(false)
            UplinkRepository.postStatusMessage("BLE scan error ($errorCode)")
        }
    }

    private fun handleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val record = result.scanRecord ?: return

        // Strict pairing privacy: only surface NX hardware explicitly broadcasting
        // Manufacturer Data 0xFFFF = ['N', 'X', 0x01] (Tools -> NX-Uplink -> Add New Device)
        val mfg = record.getManufacturerSpecificData(0xFFFF) ?: return
        val isPairingMode = mfg.size >= 3 &&
            mfg[0] == 'N'.code.toByte() &&
            mfg[1] == 'X'.code.toByte() &&
            mfg[2] == 0x01.toByte()
        if (!isPairingMode) return

        val advName = record.deviceName ?: device.name ?: ""
        val displayName = advName.ifBlank { "NX-ISD" }
        UplinkRepository.onDeviceScanned(
            ScannedNxDevice(
                address = device.address,
                name = displayName,
                rssi = result.rssi,
                deviceType = NxDeviceType.fromName(displayName),
                lastSeenMs = System.currentTimeMillis()
            )
        )
    }

    private fun startBleScan() {
        if (!UplinkRepository.hasBlePermissions(this)) {
            UplinkRepository.postStatusMessage("Bluetooth permissions missing")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            UplinkRepository.postStatusMessage("Bluetooth is off")
            return
        }
        if (isScanning) return

        bleScanner = adapter.bluetoothLeScanner
        val scanner = bleScanner ?: run {
            UplinkRepository.postStatusMessage("BLE scanner unavailable")
            return
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, scanCallback)
            isScanning = true
            UplinkRepository.onScanningChanged(true)
            handler.removeCallbacks(stopScanRunnable)
            handler.postDelayed(stopScanRunnable, SCAN_TIMEOUT_MS)
        } catch (e: Exception) {
            Log.e(TAG, "startScan error: ${e.message}")
            isScanning = false
            UplinkRepository.onScanningChanged(false)
        }
    }

    private fun stopBleScan() {
        handler.removeCallbacks(stopScanRunnable)
        if (!isScanning) return
        try {
            bleScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        isScanning = false
        UplinkRepository.onScanningChanged(false)
    }

    // ==================== GATT CONNECTION & RECONNECT ====================

    private fun connectInternal(address: String, autoConnect: Boolean) {
        if (!UplinkRepository.hasBlePermissions(this)) return
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            UplinkRepository.onConnectionStateChanged(ConnectionState.RECONNECTING, null)
            updateNotification("Bluetooth off • waiting to reconnect")
            return
        }

        handler.removeCallbacks(reconnectRunnable)
        closeGatt()

        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid BLE address: $address")
            UplinkRepository.postStatusMessage("Invalid Bluetooth address")
            UplinkRepository.onConnectionStateChanged(ConnectionState.DISCONNECTED, null)
            return
        }

        val nextState = if (autoConnect) ConnectionState.RECONNECTING else ConnectionState.CONNECTING
        UplinkRepository.onConnectionStateChanged(nextState, null)
        updateNotification(if (autoConnect) "Waiting for $targetName…" else "Connecting to $targetName…")

        activeGatt = device.connectGatt(this, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun scheduleReconnect(delayMs: Long = RECONNECT_DELAY_MS) {
        handler.removeCallbacks(reconnectRunnable)
        if (shouldStayConnected && targetAddress != null) {
            handler.postDelayed(reconnectRunnable, delayMs)
        }
    }

    private fun closeGatt() {
        handler.removeCallbacks(keepaliveRunnable)
        synchronized(writeQueue) {
            writeQueue.clear()
            writeInFlight = false
        }
        rxLineBuffer.setLength(0)
        telemetryChar = null
        commandChar = null
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (gatt != activeGatt) {
                gatt.close()
                return
            }

            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                Log.i(TAG, "Connected to ${gatt.device.address}, requesting MTU 512")
                handler.post {
                    updateNotification("Connected • handshaking…")
                    gatt.requestMtu(512)
                }
            } else {
                Log.w(TAG, "GATT disconnected (status=$status, newState=$newState)")
                handler.post {
                    closeGatt()
                    if (shouldStayConnected && targetAddress != null) {
                        UplinkRepository.onConnectionStateChanged(ConnectionState.RECONNECTING, null)
                        updateNotification("Link lost • waiting for $targetName…")
                        scheduleReconnect(RECONNECT_DELAY_MS)
                    } else {
                        UplinkRepository.onConnectionStateChanged(ConnectionState.DISCONNECTED, null)
                    }
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (gatt != activeGatt) return
            Log.i(TAG, "MTU negotiated: $mtu (status=$status)")
            handler.post { gatt.discoverServices() }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (gatt != activeGatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "Service discovery failed: $status")
                handler.post {
                    closeGatt()
                    scheduleReconnect(RECONNECT_DELAY_MS)
                }
                return
            }

            val service = gatt.getService(UplinkProtocol.SERVICE_UUID)
            if (service == null) {
                Log.e(TAG, "NX-Uplink GATT service not found on ${gatt.device.address}")
                handler.post {
                    UplinkRepository.postStatusMessage("Not an NX-Uplink GATT device")
                    shouldStayConnected = false
                    closeGatt()
                    UplinkRepository.onConnectionStateChanged(ConnectionState.DISCONNECTED, null)
                    stopForegroundCompat()
                    stopSelf()
                }
                return
            }

            telemetryChar = service.getCharacteristic(UplinkProtocol.TELEMETRY_CHAR_UUID)
            commandChar = service.getCharacteristic(UplinkProtocol.COMMAND_CHAR_UUID)

            val tChar = telemetryChar
            if (tChar == null || commandChar == null) {
                Log.e(TAG, "Required NX-Uplink characteristics missing")
                handler.post {
                    closeGatt()
                    scheduleReconnect(RECONNECT_DELAY_MS)
                }
                return
            }

            handler.post {
                gatt.setCharacteristicNotification(tChar, true)
                val cccd = tChar.getDescriptor(UplinkProtocol.CCCD_UUID)
                if (cccd != null) {
                    writeDescriptorCompat(gatt, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    onLinkReady(gatt)
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (gatt != activeGatt) return
            if (descriptor.uuid == UplinkProtocol.CCCD_UUID) {
                handler.post { onLinkReady(gatt) }
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (gatt != activeGatt) return
            handler.post {
                writeInFlight = false
                drainWriteQueue()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (gatt != activeGatt) return
            if (characteristic.uuid == UplinkProtocol.TELEMETRY_CHAR_UUID) {
                handleIncomingBytes(gatt.device.address, value)
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (gatt != activeGatt) return
            if (characteristic.uuid == UplinkProtocol.TELEMETRY_CHAR_UUID) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                handleIncomingBytes(gatt.device.address, value)
            }
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (gatt != activeGatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                UplinkRepository.onRssiUpdated(rssi)
            }
        }
    }

    private fun onLinkReady(gatt: BluetoothGatt) {
        UplinkRepository.onConnectionStateChanged(ConnectionState.CONNECTED, gatt.device.address)
        updateNotification("Connected • syncing…")
        gatt.readRemoteRssi()

        // Handshake: device identity + current sensors + sync local time
        enqueueCommand(UplinkProtocol.cmdSysInfo())
        enqueueCommand(UplinkProtocol.cmdSysSensors())
        enqueueCommand(UplinkProtocol.cmdRtcSyncNow())

        if (UplinkRepository.isUiForeground.value) {
            UplinkProtocol.cmdStreamStart(1).forEach { enqueueCommand(it) }
            handler.removeCallbacks(keepaliveRunnable)
            handler.postDelayed(keepaliveRunnable, FG_RSSI_INTERVAL_MS)
        } else {
            enqueueCommand(UplinkProtocol.cmdStreamStop())
            handler.removeCallbacks(keepaliveRunnable)
            handler.postDelayed(keepaliveRunnable, BG_KEEPALIVE_INTERVAL_MS)
        }
    }

    private fun onUiVisibilityChanged(isForeground: Boolean) {
        handler.post {
            if (activeGatt == null || UplinkRepository.connectionState.value != ConnectionState.CONNECTED) {
                return@post
            }
            handler.removeCallbacks(keepaliveRunnable)
            if (isForeground) {
                enqueueCommand(UplinkProtocol.cmdSysSensors())
                UplinkProtocol.cmdStreamStart(1).forEach { enqueueCommand(it) }
                handler.postDelayed(keepaliveRunnable, FG_RSSI_INTERVAL_MS)
            } else {
                // Save ESP32-S3 battery while app is in background
                enqueueCommand(UplinkProtocol.cmdStreamStop())
                handler.postDelayed(keepaliveRunnable, BG_KEEPALIVE_INTERVAL_MS)
            }
        }
    }

    // ==================== COMMAND TX QUEUE & RX FRAMING ====================

    private fun enqueueCommand(command: String): Boolean {
        val gatt = activeGatt
        val cChar = commandChar
        if (gatt == null || cChar == null || UplinkRepository.connectionState.value != ConnectionState.CONNECTED) {
            return false
        }
        val payload = (command.trim() + "\n").toByteArray(StandardCharsets.UTF_8)
        synchronized(writeQueue) {
            if (writeQueue.size >= 24) {
                writeQueue.removeFirst()
            }
            writeQueue.addLast(payload)
        }
        handler.post { drainWriteQueue() }
        return true
    }

    private fun drainWriteQueue() {
        val gatt = activeGatt ?: return
        val cChar = commandChar ?: return
        val nextBytes: ByteArray = synchronized(writeQueue) {
            if (writeInFlight || writeQueue.isEmpty()) return
            writeInFlight = true
            writeQueue.removeFirst()
        }

        val ok = writeCharacteristicCompat(gatt, cChar, nextBytes)
        if (!ok) {
            writeInFlight = false
        }
    }

    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        value: ByteArray
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val res = gatt.writeCharacteristic(char, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                res == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                char.value = value
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(char)
            }
        } catch (e: Exception) {
            Log.e(TAG, "writeCharacteristic failed: ${e.message}")
            false
        }
    }

    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, value)
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = value
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(descriptor)
            }
        } catch (e: Exception) {
            Log.e(TAG, "writeDescriptor failed: ${e.message}")
        }
    }

    private fun handleIncomingBytes(address: String, bytes: ByteArray) {
        val text = String(bytes, StandardCharsets.UTF_8)
        synchronized(rxLineBuffer) {
            rxLineBuffer.append(text)
            if (rxLineBuffer.length > 4096) {
                rxLineBuffer.setLength(0)
                return
            }

            while (true) {
                val nl = rxLineBuffer.indexOf("\n")
                if (nl >= 0) {
                    val line = rxLineBuffer.substring(0, nl).trim()
                    rxLineBuffer.delete(0, nl + 1)
                    if (line.isNotEmpty()) {
                        dispatchParsedLine(address, line)
                    }
                } else {
                    // Backwards compatibility with older firmware that sends raw JSON without '\n'
                    val current = rxLineBuffer.toString().trim()
                    if (current.startsWith("{") && current.endsWith("}")) {
                        rxLineBuffer.setLength(0)
                        dispatchParsedLine(address, current)
                    }
                    break
                }
            }
        }
    }

    private fun dispatchParsedLine(address: String, line: String) {
        val packet = UplinkProtocol.parseLine(line) ?: return
        UplinkRepository.onPacketReceived(address, packet)

        when (packet) {
            is UplinkPacket.Info -> {
                if (packet.info.deviceId.isNotBlank()) {
                    targetName = packet.info.deviceId
                }
                val batt = UplinkRepository.telemetry.value?.battPercent ?: -1
                val rev = packet.info.hwRev
                val statusLine = if (batt >= 0) {
                    "Connected ($rev) • $batt%"
                } else {
                    "Connected ($rev)"
                }
                handler.post { updateNotification(statusLine) }
            }

            is UplinkPacket.Telemetry -> {
                val s = packet.snapshot
                if (s.battPercent >= 0) {
                    val chg = if (s.charging) " • Charging" else ""
                    val voltStr = String.format("%.2fV", s.voltage)
                    handler.post { updateNotification("Connected • ${s.battPercent}% ($voltStr)$chg") }
                }
            }

            else -> Unit
        }
    }
}

