package com.nx.uplink.ui.device

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nx.uplink.ble.UplinkRepository
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.data.NxDeviceType
import com.nx.uplink.data.SavedDevice
import com.nx.uplink.data.ScannedNxDevice
import com.nx.uplink.ui.components.TacticalBackgroundGrid
import com.nx.uplink.ui.components.TacticalHamburgerButton
import com.nx.uplink.ui.theme.*

/**
 * Real device fleet screen: lists paired NX hardware with live BLE status
 * and provides live Bluetooth LE discovery to pair new devices.
 */
@Composable
fun DeviceListScreen(
    savedDevices: List<SavedDevice>,
    activeAddress: String?,
    connectedAddress: String?,
    connectionState: ConnectionState,
    batteryPercent: Int?,
    isScanning: Boolean,
    scanResults: List<ScannedNxDevice>,
    openScanTrigger: Int = 0,
    onRequestPermissions: () -> Unit,
    onOpenDrawer: () -> Unit,
    onSelectSavedDevice: (SavedDevice) -> Unit,
    onConnectScannedDevice: (ScannedNxDevice) -> Unit,
    onDisconnect: () -> Unit,
    onForgetDevice: (SavedDevice) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    val context = LocalContext.current
    var showScanDialog by remember { mutableStateOf(false) }
    var deviceToForget by remember { mutableStateOf<SavedDevice?>(null) }

    LaunchedEffect(openScanTrigger) {
        if (openScanTrigger > 0) {
            showScanDialog = true
            if (UplinkRepository.hasBlePermissions(context) && UplinkRepository.isBluetoothEnabled(context)) {
                onStartScan()
            }
        }
    }

    DisposableEffect(showScanDialog) {
        onDispose {
            if (showScanDialog) {
                onStopScan()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
    ) {
        TacticalBackgroundGrid()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TacticalHamburgerButton(onClick = onOpenDrawer)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "NX-Uplink",
                    fontFamily = CircuitForem,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmberBright,
                    letterSpacing = 1.sp
                )
            }

            // Body
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Devices",
                    fontFamily = CircuitForem,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                if (savedDevices.isEmpty()) {
                    // Clean empty state (no fake/demo devices)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(TacticalSurfaceElevated)
                            .border(1.dp, TacticalBorder, RoundedCornerShape(16.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BluetoothSearching,
                                contentDescription = null,
                                tint = AmberBright,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "NO PAIRED HARDWARE",
                                fontFamily = CircuitForem,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "Power on your NX-ISD and scan over Bluetooth LE to establish a persistent background link.",
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    savedDevices.forEach { device ->
                        val isThisConnected = connectedAddress?.equals(device.address, ignoreCase = true) == true &&
                            connectionState == ConnectionState.CONNECTED
                        val isThisActive = activeAddress?.equals(device.address, ignoreCase = true) == true
                        val (statusLabel, statusColor) = when {
                            isThisConnected -> "Connected" to NominalGreen
                            isThisActive && connectionState == ConnectionState.CONNECTING -> "Connecting…" to CautionYellow
                            isThisActive && connectionState == ConnectionState.RECONNECTING -> "Reconnecting…" to AmberBright
                            else -> "Tap to connect" to TextDim
                        }

                        val battLabel = if (isThisConnected && batteryPercent != null && batteryPercent >= 0) {
                            "$batteryPercent%"
                        } else {
                            null
                        }

                        val subtitle = buildString {
                            append(device.deviceType.label)
                            if (!device.hwRev.isNullOrBlank()) {
                                append(" • ")
                                append(device.hwRev)
                            }
                        }

                        PairedDeviceCard(
                            name = device.deviceId ?: device.name,
                            subtitle = subtitle,
                            address = device.address,
                            status = statusLabel,
                            statusColor = statusColor,
                            batteryText = battLabel,
                            isWatch = device.deviceType != NxDeviceType.NX_EDGE,
                            isConnected = isThisConnected,
                            onClick = { onSelectSavedDevice(device) },
                            onForgetClick = { deviceToForget = device }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Scan & Connect Button
                Button(
                    onClick = {
                        showScanDialog = true
                        if (!UplinkRepository.hasBlePermissions(context)) {
                            onRequestPermissions()
                        } else if (UplinkRepository.isBluetoothEnabled(context)) {
                            onStartScan()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalSurfaceElevated,
                        contentColor = AmberBright
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .border(1.dp, AmberMid.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Scan & Connect Device",
                        fontFamily = TypewriterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (connectionState != ConnectionState.DISCONNECTED) {
                    TextButton(
                        onClick = onDisconnect,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = "Stop background link",
                            fontFamily = TypewriterFont,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }

    // Live BLE Scanner Dialog
    if (showScanDialog) {
        val hasPerms = UplinkRepository.hasBlePermissions(context)
        val btOn = UplinkRepository.isBluetoothEnabled(context)

        AlertDialog(
            onDismissRequest = {
                onStopScan()
                showScanDialog = false
            },
            containerColor = TacticalSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scan NX Hardware",
                        fontFamily = CircuitForem,
                        fontSize = 18.sp,
                        color = AmberBright
                    )
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = AmberBright,
                            strokeWidth = 2.dp
                        )
                    } else if (hasPerms && btOn) {
                        IconButton(
                            onClick = onStartScan,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Rescan",
                                tint = AmberBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        !hasPerms -> {
                            Text(
                                text = "Bluetooth scan and connect permissions are needed to find your NX-ISD.",
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            Button(
                                onClick = onRequestPermissions,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberBright,
                                    contentColor = OledBlack
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("GRANT PERMISSIONS", fontFamily = CircuitForem, fontWeight = FontWeight.Bold)
                            }
                        }

                        !btOn -> {
                            Text(
                                text = "Bluetooth is turned off. Enable Bluetooth on your phone, then tap Rescan.",
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                color = CautionYellow
                            )
                        }

                        scanResults.isEmpty() -> {
                            Text(
                                text = if (isScanning) {
                                    "Listening for NX devices in pairing mode…\n\nOn your watch: Tools → NX-Uplink → Activate → + Add New Device."
                                } else {
                                    "No pairing NX devices found.\n\nOn your watch: Tools → NX-Uplink → Activate → + Add New Device, then tap Rescan."
                                },
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }

                        else -> {
                            Text(
                                text = "Tap a device to pair & connect:",
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            scanResults.forEach { scanned ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(OledBlack)
                                        .border(1.dp, AmberMid.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .clickable {
                                            showScanDialog = false
                                            onConnectScannedDevice(scanned)
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = scanned.name,
                                            fontFamily = CircuitForem,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmberBright
                                        )
                                        Text(
                                            text = "${scanned.address} • ${scanned.rssi} dBm",
                                            fontFamily = TypewriterFont,
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = AmberBright
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (hasPerms && btOn && !isScanning) {
                    TextButton(onClick = onStartScan) {
                        Text("Rescan", fontFamily = TypewriterFont, color = AmberBright, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onStopScan()
                        showScanDialog = false
                    }
                ) {
                    Text("Close", fontFamily = TypewriterFont, color = TextSecondary)
                }
            }
        )
    }

    // Confirm Forget Device Dialog
    deviceToForget?.let { target ->
        AlertDialog(
            onDismissRequest = { deviceToForget = null },
            containerColor = TacticalSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Remove Device",
                    fontFamily = CircuitForem,
                    fontSize = 18.sp,
                    color = AmberBright
                )
            },
            text = {
                Text(
                    text = "Forget ${target.deviceId ?: target.name} (${target.address}) and stop automatic background reconnection?",
                    fontFamily = TypewriterFont,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onForgetDevice(target)
                        deviceToForget = null
                    }
                ) {
                    Text("Remove", fontFamily = TypewriterFont, color = AlertRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deviceToForget = null }) {
                    Text("Cancel", fontFamily = TypewriterFont, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PairedDeviceCard(
    name: String,
    subtitle: String,
    address: String,
    status: String,
    statusColor: Color,
    batteryText: String?,
    isWatch: Boolean,
    isConnected: Boolean,
    onClick: () -> Unit,
    onForgetClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TacticalSurfaceElevated)
            .border(
                width = if (isConnected) 1.3.dp else 1.dp,
                color = if (isConnected) AmberMid.copy(alpha = 0.7f) else TacticalBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .background(OledBlack, CircleShape)
                    .border(1.dp, if (isConnected) AmberBright else TacticalBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isWatch) {
                    Canvas(modifier = Modifier.size(26.dp)) {
                        val stroke = 2.dp.toPx()
                        val color = if (isConnected) AmberBright else TextSecondary
                        drawCircle(color = color, radius = size.width * 0.36f, style = Stroke(stroke))
                        drawLine(color, Offset(size.width * 0.35f, 0f), Offset(size.width * 0.35f, size.height * 0.14f), stroke)
                        drawLine(color, Offset(size.width * 0.65f, 0f), Offset(size.width * 0.65f, size.height * 0.14f), stroke)
                        drawLine(color, Offset(size.width * 0.35f, size.height * 0.86f), Offset(size.width * 0.35f, size.height), stroke)
                        drawLine(color, Offset(size.width * 0.65f, size.height * 0.86f), Offset(size.width * 0.65f, size.height), stroke)
                    }
                } else {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        val stroke = 2.dp.toPx()
                        val color = if (isConnected) AmberBright else TextSecondary
                        drawRect(
                            color = color,
                            topLeft = Offset(size.width * 0.15f, size.height * 0.1f),
                            size = androidx.compose.ui.geometry.Size(size.width * 0.7f, size.height * 0.8f),
                            style = Stroke(stroke)
                        )
                        drawLine(color, Offset(size.width * 0.35f, size.height * 0.9f), Offset(size.width * 0.35f, size.height), stroke)
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontFamily = CircuitForem,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isConnected) AmberBright else TextPrimary
                )
                Text(
                    text = subtitle,
                    fontFamily = TypewriterFont,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Canvas(modifier = Modifier.size(7.dp)) {
                        drawCircle(color = statusColor)
                    }
                    Text(
                        text = status,
                        fontFamily = TypewriterFont,
                        fontSize = 12.sp,
                        color = statusColor
                    )
                    if (batteryText != null) {
                        Text(
                            text = "• $batteryText",
                            fontFamily = TypewriterFont,
                            fontSize = 12.sp,
                            color = TextPrimary
                        )
                    }
                }
                Text(
                    text = address,
                    fontFamily = TypewriterFont,
                    fontSize = 10.sp,
                    color = TextDim
                )
            }

            IconButton(
                onClick = onForgetClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Forget device",
                    tint = TextDim,
                    modifier = Modifier.size(18.dp)
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (isConnected) AmberBright else TextDim,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
