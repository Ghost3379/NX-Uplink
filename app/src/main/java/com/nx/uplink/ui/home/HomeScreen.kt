package com.nx.uplink.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nx.uplink.ble.UplinkRepository
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.data.DeviceInfo
import com.nx.uplink.data.SavedDevice
import com.nx.uplink.data.TelemetrySnapshot
import com.nx.uplink.ui.components.DeviceQuickViewDialog
import com.nx.uplink.ui.components.TacticalBackgroundGrid
import com.nx.uplink.ui.components.TacticalHamburgerButton
import com.nx.uplink.ui.submenu.SubMenuScreen
import com.nx.uplink.ui.theme.*

@Composable
fun HomeScreen(
    device: SavedDevice?,
    connectionState: ConnectionState,
    deviceInfo: DeviceInfo?,
    telemetry: TelemetrySnapshot?,
    rssi: Int?,
    onOpenDrawer: () -> Unit = {},
    onNavigateFleet: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onDisconnect: () -> Unit = {}
) {
    val context = LocalContext.current
    var activeSubMenu by remember { mutableStateOf<String?>(null) }
    var showQuickView by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (activeSubMenu != null) {
            activeSubMenu = null
        } else {
            onNavigateFleet()
        }
    }

    val displayName = deviceInfo?.deviceId?.ifBlank { null } ?: device?.deviceId ?: device?.name ?: "NX-ISD"
    val battPct = telemetry?.battPercent?.takeIf { it >= 0 }
    val battVoltStr = telemetry?.let { String.format("%.2f V", it.voltage) } ?: "-- V"

    val statusDotColor = when (connectionState) {
        ConnectionState.CONNECTED -> NominalGreen
        ConnectionState.CONNECTING -> CautionYellow
        ConnectionState.RECONNECTING -> AmberBright
        ConnectionState.DISCONNECTED -> TextDim
    }

    val (careTitle, careSubtitle, careAction, careOptimal) = when (connectionState) {
        ConnectionState.DISCONNECTED -> Quad(
            "Offline",
            "Device disconnected • background link paused",
            "RECONNECT",
            false
        )
        ConnectionState.CONNECTING -> Quad(
            "Linking",
            "Establishing BLE GATT connection…",
            "RETRY",
            false
        )
        ConnectionState.RECONNECTING -> Quad(
            "Standby",
            "Auto-reconnecting in background when in range",
            "RETRY NOW",
            false
        )
        ConnectionState.CONNECTED -> {
            val lowBatt = battPct != null && battPct <= 15
            val sensorCount = deviceInfo?.sensors?.onlineCount
            val rtcStr = telemetry?.rtcTime?.takeIf { it != "--:--:--" }
            val sub = buildString {
                if (sensorCount != null) append("$sensorCount/6 sensors online")
                else append("BLE link active")
                if (rtcStr != null) append(" • $rtcStr")
            }
            if (lowBatt) {
                Quad("Low Power", "Battery at $battPct% ($battVoltStr)", "SYNC NOW", false)
            } else {
                Quad("Nominal", sub, "SYNC & REFRESH", true)
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = OledBlack
    ) {
        Crossfade(
            targetState = activeSubMenu,
            animationSpec = tween(350),
            label = "SubMenuNavigation"
        ) { currentSubMenu ->
            if (currentSubMenu != null) {
                SubMenuScreen(
                    nodeId = currentSubMenu,
                    device = device,
                    connectionState = connectionState,
                    deviceInfo = deviceInfo,
                    telemetry = telemetry,
                    onBackClicked = { activeSubMenu = null }
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    TacticalBackgroundGrid()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TacticalHamburgerButton(onClick = onOpenDrawer)

                            Text(
                                text = displayName,
                                fontFamily = CircuitForem,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = AmberBright,
                                letterSpacing = 1.5.sp
                            )

                            // Live Status + Battery Info Pill
                            Box(
                                modifier = Modifier
                                    .background(TacticalSurfaceElevated, shape = RoundedCornerShape(8.dp))
                                    .border(1.dp, AmberMid.copy(alpha = 0.6f), shape = RoundedCornerShape(8.dp))
                                    .clickable { showQuickView = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(statusDotColor, CircleShape)
                                    )
                                    Text(
                                        text = battPct?.let { "$it%" } ?: "--%",
                                        fontFamily = TypewriterFont,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "INFO",
                                        fontFamily = CircuitForem,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AmberBright,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // ZONE 1: Live Health & Link Status Overview
                        DeviceCareCard(
                            statusTitle = careTitle,
                            statusSubtitle = careSubtitle,
                            actionLabel = careAction,
                            isOptimal = careOptimal,
                            onActionClicked = {
                                if (connectionState == ConnectionState.CONNECTED) {
                                    UplinkRepository.syncRtcNow()
                                    UplinkRepository.refreshNow()
                                    Toast.makeText(context, "Synced RTC & refreshed telemetry", Toast.LENGTH_SHORT).show()
                                } else {
                                    onReconnect()
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(36.dp))

                        // ZONE 2: WayneTech 5-Hexagon Subsystem Cluster
                        HexSubsystemHub(
                            onNodeSelected = { nodeKey ->
                                activeSubMenu = nodeKey
                            }
                        )

                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
        }
    }

    if (showQuickView) {
        DeviceQuickViewDialog(
            deviceName = displayName,
            deviceType = device?.deviceType?.label ?: "Tactical Biometric Watch",
            connectionState = connectionState,
            batteryPercent = battPct,
            batteryVoltage = battVoltStr,
            isCharging = telemetry?.charging ?: false,
            softwareVersion = deviceInfo?.fwVersion ?: device?.fwVersion ?: "Waiting for handshake…",
            deviceId = deviceInfo?.deviceId?.ifBlank { null } ?: device?.deviceId ?: displayName,
            macAddress = device?.address ?: "--",
            hardwareRev = deviceInfo?.hwRev ?: device?.hwRev ?: "Detecting…",
            pcbCode = device?.pcbCode,
            storageLabel = deviceInfo?.let {
                "${it.storage} (${if (it.sdReady) "Online" else "Unmounted"})"
            } ?: device?.storageName ?: "--",
            rtcLabel = telemetry?.let {
                if (it.rtcTime != "--:--:--") "${it.rtcTime} (${it.rtcDate})" else "Not synced"
            } ?: "--",
            rssiDbm = rssi,
            onDisconnect = onDisconnect,
            onDismiss = { showQuickView = false }
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
