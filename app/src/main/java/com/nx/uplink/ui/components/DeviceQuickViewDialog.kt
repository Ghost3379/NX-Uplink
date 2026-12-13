package com.nx.uplink.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.ui.theme.*

/**
 * Tactical device quick-view popup dialog populated from live BLE telemetry & sys.info.
 */
@Composable
fun DeviceQuickViewDialog(
    deviceName: String,
    deviceType: String,
    connectionState: ConnectionState,
    batteryPercent: Int?,
    batteryVoltage: String,
    isCharging: Boolean,
    softwareVersion: String,
    deviceId: String,
    macAddress: String,
    hardwareRev: String,
    pcbCode: String?,
    storageLabel: String,
    rtcLabel: String,
    rssiDbm: Int?,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val (badgeText, badgeColor) = when (connectionState) {
        ConnectionState.CONNECTED -> "CONNECTED" to NominalGreen
        ConnectionState.CONNECTING -> "CONNECTING" to CautionYellow
        ConnectionState.RECONNECTING -> "RECONNECTING" to AmberBright
        ConnectionState.DISCONNECTED -> "OFFLINE" to TextDim
    }

    val clampedBattery = (batteryPercent ?: 0).coerceIn(0, 100)

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(TacticalSurfaceElevated)
                .border(1.2.dp, AmberMid.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = deviceName,
                            fontFamily = CircuitForem,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = AmberBright,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = deviceType,
                            fontFamily = TypewriterFont,
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .background(OledBlack, RoundedCornerShape(6.dp))
                            .border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(badgeColor, CircleShape)
                        )
                        Text(
                            text = badgeText,
                            fontFamily = TypewriterFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                    }
                }

                HorizontalDivider(color = TacticalBorder, thickness = 1.dp)

                // Live Battery Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledBlack)
                        .border(1.dp, TacticalBorder, RoundedCornerShape(10.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "BATTERY STATUS",
                                fontFamily = TypewriterFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextDim
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (batteryPercent != null && batteryPercent >= 0) "$batteryPercent%" else "--%",
                                    fontFamily = CircuitForem,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberBright
                                )
                                Text(
                                    text = "• $batteryVoltage",
                                    fontFamily = TypewriterFont,
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            Text(
                                text = if (isCharging) "MAX17048 • Charging" else "MAX17048 Fuel Gauge",
                                fontFamily = TypewriterFont,
                                fontSize = 10.sp,
                                color = if (isCharging) NominalGreen else TextDim
                            )
                        }

                        Box(
                            modifier = Modifier.size(width = 44.dp, height = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val stroke = 1.5.dp.toPx()
                                val bodyWidth = size.width - 4.dp.toPx()
                                val bodyHeight = size.height

                                drawRoundRect(
                                    color = AmberBright,
                                    topLeft = Offset(0f, 0f),
                                    size = Size(bodyWidth, bodyHeight),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                    style = Stroke(stroke)
                                )
                                drawRoundRect(
                                    color = AmberBright,
                                    topLeft = Offset(bodyWidth, bodyHeight * 0.28f),
                                    size = Size(3.dp.toPx(), bodyHeight * 0.44f),
                                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                                )
                                val fillPadding = 2.5.dp.toPx()
                                val fillWidth = (bodyWidth - fillPadding * 2) * (clampedBattery / 100f)
                                if (fillWidth > 0f) {
                                    drawRoundRect(
                                        color = if (clampedBattery <= 15) AlertRed else NominalGreen,
                                        topLeft = Offset(fillPadding, fillPadding),
                                        size = Size(fillWidth, bodyHeight - fillPadding * 2),
                                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                                    )
                                }
                            }
                        }
                    }
                }

                // Real Hardware Info Table
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledBlack)
                        .border(1.dp, TacticalBorder, RoundedCornerShape(10.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickViewInfoRow(label = "Firmware", value = softwareVersion)
                    QuickViewInfoRow(label = "Device ID", value = deviceId)
                    QuickViewInfoRow(label = "Hardware Rev", value = hardwareRev)
                    QuickViewInfoRow(label = "PCB Code", value = pcbCode ?: "Unregistered")
                    QuickViewInfoRow(label = "BLE Address", value = macAddress)
                    QuickViewInfoRow(label = "Signal", value = rssiDbm?.let { "$it dBm" } ?: "--")
                    QuickViewInfoRow(label = "RTC Clock", value = rtcLabel)
                    QuickViewInfoRow(label = "Storage", value = storageLabel)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (connectionState != ConnectionState.DISCONNECTED) {
                        Button(
                            onClick = {
                                onDisconnect()
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TacticalSurface,
                                contentColor = AlertRed
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .border(1.dp, AlertRed.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        ) {
                            Text(
                                text = "Disconnect",
                                fontFamily = TypewriterFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalSurface,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .border(1.dp, TacticalBorder, RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = "Close",
                            fontFamily = TypewriterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickViewInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = TypewriterFont,
            fontSize = 11.sp,
            color = TextDim
        )
        Text(
            text = value,
            fontFamily = TypewriterFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
    }
}
