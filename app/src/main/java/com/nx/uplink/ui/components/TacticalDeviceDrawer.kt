package com.nx.uplink.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.data.SavedDevice
import com.nx.uplink.ui.theme.*

/**
 * Clean sidepanel drawer showing real paired NX devices and quick actions.
 */
@Composable
fun TacticalDeviceDrawer(
    savedDevices: List<SavedDevice>,
    selectedAddress: String?,
    connectedAddress: String?,
    connectionState: ConnectionState,
    onSelectDevice: (SavedDevice) -> Unit,
    onNavigateFleet: () -> Unit,
    onConnectNewDevice: () -> Unit,
    onDisconnect: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = OledBlack,
        drawerContentColor = TextPrimary,
        modifier = Modifier
            .fillMaxHeight()
            .width(300.dp)
            .border(width = 1.dp, color = TacticalBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(20.dp)
        ) {
            Text(
                text = "NX-Uplink",
                fontFamily = CircuitForem,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = AmberBright,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider(color = TacticalBorder, thickness = 1.dp)
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "PAIRED DEVICES",
                fontFamily = CircuitForem,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = TextSecondary,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (savedDevices.isEmpty()) {
                Text(
                    text = "No paired devices yet.",
                    fontFamily = TypewriterFont,
                    fontSize = 12.sp,
                    color = TextDim,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                savedDevices.forEach { device ->
                    val isThisConnected = connectedAddress?.equals(device.address, ignoreCase = true) == true
                    val isThisSelected = selectedAddress?.equals(device.address, ignoreCase = true) == true
                    val (statusText, statusColor) = when {
                        isThisConnected && connectionState == ConnectionState.CONNECTED -> "Connected" to NominalGreen
                        isThisSelected && connectionState == ConnectionState.CONNECTING -> "Connecting…" to CautionYellow
                        isThisSelected && connectionState == ConnectionState.RECONNECTING -> "Reconnecting…" to AmberBright
                        else -> "Offline" to TextDim
                    }

                    DrawerDeviceRow(
                        name = device.deviceId ?: device.name,
                        type = device.hwRev ?: device.deviceType.label,
                        status = statusText,
                        statusColor = statusColor,
                        isSelected = isThisSelected,
                        onClick = {
                            onSelectDevice(device)
                            onCloseDrawer()
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = TacticalBorder, thickness = 1.dp)
            Spacer(modifier = Modifier.height(16.dp))

            DrawerActionRow(
                icon = Icons.Default.GridView,
                label = "All Devices",
                tint = AmberBright,
                onClick = {
                    onNavigateFleet()
                    onCloseDrawer()
                }
            )

            DrawerActionRow(
                icon = Icons.Default.Add,
                label = "Scan & Connect",
                tint = AmberBright,
                onClick = {
                    onConnectNewDevice()
                    onCloseDrawer()
                }
            )

            if (connectionState != ConnectionState.DISCONNECTED) {
                DrawerActionRow(
                    icon = Icons.Default.BluetoothDisabled,
                    label = "Disconnect",
                    tint = AlertRed,
                    onClick = {
                        onDisconnect()
                        onCloseDrawer()
                    }
                )
            }
        }
    }
}

@Composable
private fun DrawerActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontFamily = TypewriterFont,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
    }
}

@Composable
private fun DrawerDeviceRow(
    name: String,
    type: String,
    status: String,
    statusColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) TacticalSurfaceElevated else TacticalSurface)
            .border(
                width = 1.dp,
                color = if (isSelected) AmberBright else TacticalBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    fontFamily = CircuitForem,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) AmberBright else TextPrimary
                )
                Text(
                    text = type,
                    fontFamily = TypewriterFont,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(statusColor, CircleShape)
                )
                Text(
                    text = status,
                    fontFamily = TypewriterFont,
                    fontSize = 11.sp,
                    color = statusColor
                )
            }
        }
    }
}
