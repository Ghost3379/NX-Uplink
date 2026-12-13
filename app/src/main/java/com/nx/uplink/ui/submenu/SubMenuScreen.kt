package com.nx.uplink.ui.submenu

import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nx.uplink.ble.UplinkProtocol
import com.nx.uplink.ble.UplinkRepository
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.data.DeviceInfo
import com.nx.uplink.data.ParsedPcbCode
import com.nx.uplink.data.SavedDevice
import com.nx.uplink.data.TelemetrySnapshot
import com.nx.uplink.ui.components.PcbQrScanner
import com.nx.uplink.ui.components.TacticalBackgroundGrid
import com.nx.uplink.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SubMenuScreen(
    nodeId: String,
    device: SavedDevice?,
    connectionState: ConnectionState,
    deviceInfo: DeviceInfo?,
    telemetry: TelemetrySnapshot?,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val isOnline = connectionState == ConnectionState.CONNECTED

    val badgeLabel = when (connectionState) {
        ConnectionState.CONNECTED -> "ONLINE"
        ConnectionState.CONNECTING -> "LINKING"
        ConnectionState.RECONNECTING -> "STANDBY"
        ConnectionState.DISCONNECTED -> "OFFLINE"
    }
    val badgeColor = when (connectionState) {
        ConnectionState.CONNECTED -> NominalGreen
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> AmberBright
        ConnectionState.DISCONNECTED -> TextDim
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        TacticalBackgroundGrid()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Sub-Menu Navigation Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBackClicked,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = AmberBright
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (nodeId) {
                            "FIELD_MANUAL" -> "FIELD MANUAL"
                            "GENERAL" -> "SYSTEM & GENERAL"
                            "PERIPHERIE" -> "PERIPHERIE // SDS"
                            "NOTIFICATIONS" -> "NOTIFICATION MATRIX"
                            "HEALTH" -> "HEALTH & VITALS"
                            else -> nodeId
                        },
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CircuitForem,
                        letterSpacing = 1.5.sp
                    )
                }

                Surface(
                    color = TacticalSurfaceElevated,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.border(1.dp, badgeColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                ) {
                    Text(
                        text = badgeLabel,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            when (nodeId) {
                "FIELD_MANUAL" -> FieldManualContent(deviceInfo)
                "GENERAL" -> GeneralContent(context, device, deviceInfo, telemetry)
                "PERIPHERIE" -> PeripherieContent(context, isOnline, deviceInfo, telemetry)
                "NOTIFICATIONS" -> NotificationsContent(context, isOnline)
                "HEALTH" -> HealthContent(telemetry)
                else -> {
                    Text(
                        text = "Subsystem node initialized.",
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun FieldManualContent(deviceInfo: DeviceInfo?) {
    SubMenuCard(title = "PHYSICAL CONTROLS", icon = Icons.Default.Tune) {
        Text("• 3-Way Lever (Left/Right): Cycle application decks", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• 3-Way Lever (Push): Select / 1.2s charge for App Menu", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Back Button: Return to primary HUD watchface", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "ESTIMATED RUNTIMES", icon = Icons.Default.BatteryChargingFull) {
        Text("• Active Sensing Deck: ~14.2 Hours", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Standby Watchface HUD: ~28.0 Hours", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Deep Sleep + RTC Backup: ~120+ Hours (45nA)", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "DETECTED HARDWARE", icon = Icons.Default.DeveloperBoard) {
        Text("• Revision: NX-ISD ${deviceInfo?.hwRev ?: "--"}", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
        Text("• MCU: ${deviceInfo?.chip ?: "ESP32-S3-WROOM-1"} @ ${deviceInfo?.cpuMHz ?: 240} MHz", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
        Text("• Storage: ${deviceInfo?.storage ?: "--"}", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
    }
}

@Composable
fun GeneralContent(
    context: android.content.Context,
    device: SavedDevice?,
    deviceInfo: DeviceInfo?,
    telemetry: TelemetrySnapshot?
) {
    var showManualDialog by remember { mutableStateOf(false) }
    var manualInput by remember(device?.pcbCode) { mutableStateOf(device?.pcbCode.orEmpty()) }

    SubMenuCard(title = "HARDWARE PROVENANCE", icon = Icons.Default.QrCodeScanner) {
        val registeredCode = device?.pcbCode
        if (registeredCode.isNullOrBlank()) {
            Text(
                text = "Scan the 5x5 mm QR code on the back of your PCB to register board serial & revision.",
                color = TextSecondary,
                fontSize = 12.sp,
                fontFamily = TypewriterFont
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val addr = device?.address
                        if (addr == null) {
                            Toast.makeText(context, "Pair a device first", Toast.LENGTH_SHORT).show()
                        } else {
                            PcbQrScanner.scan(
                                context = context,
                                onScanned = { code ->
                                    UplinkRepository.registerPcbCode(context, addr, code)
                                    Toast.makeText(context, "Registered PCB: $code", Toast.LENGTH_SHORT).show()
                                },
                                onError = { err ->
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberBright, contentColor = OledBlack),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("SCAN PCB QR", fontWeight = FontWeight.Bold, fontFamily = CircuitForem)
                }

                OutlinedButton(
                    onClick = { showManualDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberMid)
                ) {
                    Text("MANUAL", fontSize = 11.sp, color = AmberBright, fontFamily = CircuitForem)
                }
            }
        } else {
            val parsed = remember(registeredCode) { ParsedPcbCode.parse(registeredCode) }
            val dateStr = remember(device.pcbRegisteredAtMs) {
                if (device.pcbRegisteredAtMs > 0L) {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(device.pcbRegisteredAtMs))
                } else "--"
            }

            Text(
                text = "VERIFIED PCB REGISTERED",
                color = NominalGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CircuitForem,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text("• Serial Code: ${parsed.rawCode}", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
            if (parsed.model != null && parsed.revision != null && parsed.unitSerial != null) {
                Text(
                    "• Board: ${parsed.model} ${parsed.revision} (Unit ${parsed.unitSerial})",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = TypewriterFont
                )
            }
            Text("• Registered: $dateStr", color = TextSecondary, fontSize = 11.sp, fontFamily = TypewriterFont)

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        PcbQrScanner.scan(
                            context = context,
                            onScanned = { code ->
                                UplinkRepository.registerPcbCode(context, device.address, code)
                                Toast.makeText(context, "Updated PCB: $code", Toast.LENGTH_SHORT).show()
                            },
                            onError = { err ->
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalSurface, contentColor = AmberBright),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.border(1.dp, AmberMid, RoundedCornerShape(8.dp))
                ) {
                    Text("RE-SCAN", fontSize = 11.sp, fontFamily = CircuitForem)
                }
                TextButton(
                    onClick = {
                        UplinkRepository.registerPcbCode(context, device.address, null)
                        Toast.makeText(context, "Cleared PCB registration", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Clear", fontSize = 12.sp, color = TextSecondary, fontFamily = TypewriterFont)
                }
            }
        }
    }

    if (showManualDialog && device != null) {
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            containerColor = TacticalSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text("Register PCB Code", fontFamily = CircuitForem, fontSize = 18.sp, color = AmberBright)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the serial printed on your PCB (e.g. NX-ISD_v1p3_dn0001):",
                        fontFamily = TypewriterFont,
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        singleLine = true,
                        placeholder = { Text("NX-ISD_v1p4_dn0001", fontFamily = TypewriterFont, fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberBright,
                            unfocusedBorderColor = TacticalBorderBright,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = AmberBright
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = manualInput.trim()
                        if (trimmed.isNotEmpty()) {
                            UplinkRepository.registerPcbCode(context, device.address, trimmed)
                            Toast.makeText(context, "Registered PCB: $trimmed", Toast.LENGTH_SHORT).show()
                        }
                        showManualDialog = false
                    }
                ) {
                    Text("Save", fontFamily = TypewriterFont, color = AmberBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text("Cancel", fontFamily = TypewriterFont, color = TextSecondary)
                }
            }
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "POWER & BATTERY (MAX17048)", icon = Icons.Default.Bolt) {
        val volt = telemetry?.let { String.format("%.2f V", it.voltage) } ?: "--"
        val soc = telemetry?.battPercent?.takeIf { it >= 0 }?.let { "$it%" } ?: "--"
        val powerState = when {
            telemetry == null -> "Waiting for telemetry…"
            telemetry.charging -> "Charging via USB-C (BQ25170)"
            telemetry.usbConnected -> "USB Connected (Full / Idle)"
            else -> "Running on LiPo battery"
        }
        Text("• Cell Voltage: $volt", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• State of Charge: $soc", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Status: $powerState", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "SILICON & MEMORY", icon = Icons.Default.Memory) {
        val heapKb = deviceInfo?.let { "${it.freeHeap / 1024} KB" } ?: "--"
        val psramMb = deviceInfo?.let { String.format("%.2f MB", it.freePsram / (1024f * 1024f)) } ?: "--"
        val uptime = deviceInfo?.let { "${it.uptimeMs / 1000}s" } ?: "--"
        Text("• Free SRAM: $heapKb", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Free Octal PSRAM: $psramMb", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Uptime: $uptime", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "STORAGE", icon = Icons.Default.SdCard) {
        Text("• Medium: ${deviceInfo?.storage ?: "--"}", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text(
            "• Mount State: ${deviceInfo?.let { if (it.sdReady) "Mounted (/sys/config.bin)" else "Not mounted (volatile)" } ?: "--"}",
            color = TextSecondary,
            fontSize = 12.sp,
            fontFamily = TypewriterFont
        )
    }
}

@Composable
fun PeripherieContent(
    context: android.content.Context,
    isOnline: Boolean,
    deviceInfo: DeviceInfo?,
    telemetry: TelemetrySnapshot?
) {
    SubMenuCard(title = "SENSOR BUS STATUS (I2C)", icon = Icons.Default.Memory) {
        val s = deviceInfo?.sensors
        if (s == null) {
            Text("Connect to NX-ISD to inspect live sensor status.", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
        } else {
            SensorRow("BNO085 (9-DOF IMU)", s.imu)
            SensorRow("BME690 (Env / MOX)", s.env)
            SensorRow("OPT3001 (Ambient Lux)", s.als)
            SensorRow("MAX30102 (Optical PPG)", s.hr)
            SensorRow("MAX17048 (Fuel Gauge)", s.fuel)
            SensorRow("RV-3028-C7 (RTC)", s.rtc)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                if (isOnline) {
                    UplinkRepository.refreshNow()
                    Toast.makeText(context, "Refreshed hardware diagnostics", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Device offline", Toast.LENGTH_SHORT).show()
                }
            },
            enabled = isOnline,
            colors = ButtonDefaults.buttonColors(containerColor = AmberBright, contentColor = OledBlack),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("REFRESH DIAGNOSTICS", fontWeight = FontWeight.Bold, fontFamily = CircuitForem)
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "RTC TIMEKEEPER (RV-3028)", icon = Icons.Default.AccessTime) {
        val currentRtc = telemetry?.let { "${it.rtcTime}  •  ${it.rtcDate}" } ?: "--:--:--"
        Text("Device clock: $currentRtc", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Spacer(modifier = Modifier.height(4.dp))
        Text("Synchronize RV-3028 RTC to phone local time.", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                if (UplinkRepository.syncRtcNow()) {
                    Toast.makeText(context, "Sent RTC sync command", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Device offline", Toast.LENGTH_SHORT).show()
                }
            },
            enabled = isOnline,
            colors = ButtonDefaults.buttonColors(containerColor = AmberBright, contentColor = OledBlack),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("SYNC RTC CLOCK", fontWeight = FontWeight.Bold, fontFamily = CircuitForem)
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "4x4 NEOPIXEL MATRIX", icon = Icons.Default.Lightbulb) {
        Text("Control the 16-LED matrix over BLE (0µA PMOS cutoff when OFF).", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MatrixPatternButton("RADAR", isOnline) {
                UplinkRepository.sendCommand(UplinkProtocol.cmdNpmPattern("cyber_radar"))
            }
            MatrixPatternButton("BREATH", isOnline) {
                UplinkRepository.sendCommand(UplinkProtocol.cmdNpmPattern("glyph_breath"))
            }
            MatrixPatternButton("OFF", isOnline) {
                UplinkRepository.sendCommand(UplinkProtocol.cmdNpmPower(false))
            }
        }
    }
}

@Composable
private fun MatrixPatternButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = TacticalSurfaceElevated, contentColor = AmberBright),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, AmberMid, RoundedCornerShape(8.dp))
    ) {
        Text(label, fontSize = 11.sp, fontFamily = CircuitForem)
    }
}

@Composable
private fun SensorRow(label: String, ready: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextPrimary, fontSize = 12.sp, fontFamily = TypewriterFont)
        Text(
            text = if (ready) "OK" else "OFFLINE",
            color = if (ready) NominalGreen else AlertRed,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = TypewriterFont
        )
    }
}

@Composable
fun NotificationsContent(context: android.content.Context, isOnline: Boolean) {
    var allowBuzzer by remember { mutableStateOf(false) }

    SubMenuCard(title = "HARDWARE FEEDBACK", icon = Icons.Default.NotificationsActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Uplink Command Buzzer Chirp", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
            Switch(
                checked = allowBuzzer,
                enabled = isOnline,
                onCheckedChange = { checked ->
                    allowBuzzer = checked
                    if (!UplinkRepository.sendCommand(UplinkProtocol.cmdBuzzerEnable(checked))) {
                        Toast.makeText(context, "Device offline", Toast.LENGTH_SHORT).show()
                    }
                },
                colors = SwitchDefaults.colors(checkedThumbColor = AmberBright, checkedTrackColor = AmberDim)
            )
        }
    }
}

@Composable
fun HealthContent(telemetry: TelemetrySnapshot?) {
    SubMenuCard(title = "MAX30102 OPTICAL PPG", icon = Icons.Default.Favorite) {
        val hrText = telemetry?.heartRate?.takeIf { it > 0 }?.let { "$it BPM" } ?: "Idle / No contact"
        val spo2Text = telemetry?.spo2?.takeIf { it > 0 }?.let { "$it%" } ?: "--"
        Text("• Heart Rate: $hrText", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Blood Oxygen: $spo2Text", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
    }

    Spacer(modifier = Modifier.height(16.dp))

    SubMenuCard(title = "ENVIRONMENT (BME690 & OPT3001)", icon = Icons.Default.Thermostat) {
        val tempStr = telemetry?.let { String.format("%.1f °C", it.temp) } ?: "--"
        val humStr = telemetry?.let { String.format("%.1f %%", it.hum) } ?: "--"
        val pressStr = telemetry?.let { String.format("%.1f hPa", it.press) } ?: "--"
        val iaqStr = telemetry?.let { "${it.iaq}" } ?: "--"
        val luxStr = telemetry?.let { String.format("%.1f lx", it.lux) } ?: "--"
        Text("• Temp / Hum: $tempStr  •  $humStr", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Barometer / IAQ: $pressStr  •  IAQ $iaqStr", color = TextPrimary, fontSize = 13.sp, fontFamily = TypewriterFont)
        Text("• Ambient Light: $luxStr", color = TextSecondary, fontSize = 12.sp, fontFamily = TypewriterFont)
    }
}

@Composable
fun SubMenuCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TacticalBorderBright, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = TacticalSurfaceElevated),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = AmberBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    color = AmberBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CircuitForem,
                    letterSpacing = 1.5.sp
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
