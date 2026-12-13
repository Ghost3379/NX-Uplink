package com.nx.uplink

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nx.uplink.ble.UplinkRepository
import com.nx.uplink.data.ConnectionState
import com.nx.uplink.ui.components.TacticalDeviceDrawer
import com.nx.uplink.ui.device.DeviceListScreen
import com.nx.uplink.ui.home.HomeScreen
import com.nx.uplink.ui.splash.SplashScreen
import com.nx.uplink.ui.theme.NXUplinkTheme
import com.nx.uplink.ui.theme.OledBlack
import kotlinx.coroutines.launch

enum class AppDestination {
    SPLASH,
    DEVICE_LIST,
    DEVICE_DASHBOARD
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UplinkRepository.init(this)

        setContent {
            NXUplinkTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = OledBlack
                ) {
                    val context = LocalContext.current
                    val savedDevices by UplinkRepository.savedDevices.collectAsState()
                    val activeAddress by UplinkRepository.activeDeviceAddress.collectAsState()
                    val connectionState by UplinkRepository.connectionState.collectAsState()
                    val connectedAddress by UplinkRepository.connectedAddress.collectAsState()
                    val telemetry by UplinkRepository.telemetry.collectAsState()
                    val deviceInfo by UplinkRepository.deviceInfo.collectAsState()
                    val rssi by UplinkRepository.rssi.collectAsState()
                    val isScanning by UplinkRepository.isScanning.collectAsState()
                    val scanResults by UplinkRepository.scanResults.collectAsState()
                    val statusMessage by UplinkRepository.lastStatusMessage.collectAsState()

                    var currentDestination by remember { mutableStateOf(AppDestination.SPLASH) }
                    var openScanTrigger by remember { mutableStateOf(0) }
                    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                    val scope = rememberCoroutineScope()

                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestMultiplePermissions()
                    ) { results ->
                        val bleReady = UplinkRepository.hasBlePermissions(context)
                        if (bleReady) {
                            UplinkRepository.resumeLastDeviceIfSaved(context)
                        } else if (results.values.any { !it }) {
                            Toast.makeText(
                                context,
                                "Bluetooth permissions are required to connect to NX hardware",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    // Surface concise status notifications from the BLE service
                    LaunchedEffect(statusMessage) {
                        if (!statusMessage.isNullOrBlank()) {
                            Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                            UplinkRepository.postStatusMessage(null)
                        }
                    }

                    // If the active device was forgotten while viewing its dashboard, return to fleet
                    LaunchedEffect(savedDevices, activeAddress, currentDestination) {
                        if (currentDestination == AppDestination.DEVICE_DASHBOARD &&
                            (activeAddress == null || savedDevices.none { it.address.equals(activeAddress, ignoreCase = true) })
                        ) {
                            currentDestination = AppDestination.DEVICE_LIST
                        }
                    }

                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = currentDestination != AppDestination.SPLASH,
                        drawerContent = {
                            TacticalDeviceDrawer(
                                savedDevices = savedDevices,
                                selectedAddress = if (currentDestination == AppDestination.DEVICE_DASHBOARD) activeAddress else null,
                                connectedAddress = connectedAddress,
                                connectionState = connectionState,
                                onSelectDevice = { device ->
                                    if (!UplinkRepository.hasBlePermissions(context)) {
                                        permissionLauncher.launch(UplinkRepository.requiredPermissions())
                                    } else {
                                        if (connectedAddress?.equals(device.address, ignoreCase = true) != true) {
                                            UplinkRepository.connect(context, device.address, device.name, device.deviceType)
                                        }
                                        currentDestination = AppDestination.DEVICE_DASHBOARD
                                    }
                                    scope.launch { drawerState.close() }
                                },
                                onNavigateFleet = {
                                    currentDestination = AppDestination.DEVICE_LIST
                                    scope.launch { drawerState.close() }
                                },
                                onConnectNewDevice = {
                                    currentDestination = AppDestination.DEVICE_LIST
                                    openScanTrigger++
                                    scope.launch { drawerState.close() }
                                },
                                onDisconnect = {
                                    UplinkRepository.disconnect(context)
                                    scope.launch { drawerState.close() }
                                },
                                onCloseDrawer = {
                                    scope.launch { drawerState.close() }
                                }
                            )
                        }
                    ) {
                        Crossfade(
                            targetState = currentDestination,
                            animationSpec = tween(350),
                            label = "MainScreenNavigation"
                        ) { destination ->
                            when (destination) {
                                AppDestination.SPLASH -> {
                                    SplashScreen(
                                        onSplashComplete = {
                                            if (!UplinkRepository.hasBlePermissions(context)) {
                                                permissionLauncher.launch(UplinkRepository.requiredPermissions())
                                            } else {
                                                UplinkRepository.resumeLastDeviceIfSaved(context)
                                            }
                                            currentDestination = if (activeAddress != null &&
                                                savedDevices.any { it.address.equals(activeAddress, ignoreCase = true) }
                                            ) {
                                                AppDestination.DEVICE_DASHBOARD
                                            } else {
                                                AppDestination.DEVICE_LIST
                                            }
                                        }
                                    )
                                }

                                AppDestination.DEVICE_LIST -> {
                                    DeviceListScreen(
                                        savedDevices = savedDevices,
                                        activeAddress = activeAddress,
                                        connectedAddress = connectedAddress,
                                        connectionState = connectionState,
                                        batteryPercent = telemetry?.battPercent,
                                        isScanning = isScanning,
                                        scanResults = scanResults,
                                        openScanTrigger = openScanTrigger,
                                        onRequestPermissions = {
                                            permissionLauncher.launch(UplinkRepository.requiredPermissions())
                                        },
                                        onOpenDrawer = {
                                            scope.launch { drawerState.open() }
                                        },
                                        onSelectSavedDevice = { device ->
                                            if (!UplinkRepository.hasBlePermissions(context)) {
                                                permissionLauncher.launch(UplinkRepository.requiredPermissions())
                                            } else {
                                                val alreadyActive = connectedAddress?.equals(device.address, ignoreCase = true) == true &&
                                                    connectionState == ConnectionState.CONNECTED
                                                if (!alreadyActive) {
                                                    UplinkRepository.connect(context, device.address, device.name, device.deviceType)
                                                }
                                                currentDestination = AppDestination.DEVICE_DASHBOARD
                                            }
                                        },
                                        onConnectScannedDevice = { scanned ->
                                            UplinkRepository.stopScan(context)
                                            UplinkRepository.connect(context, scanned.address, scanned.name, scanned.deviceType)
                                            currentDestination = AppDestination.DEVICE_DASHBOARD
                                        },
                                        onDisconnect = {
                                            UplinkRepository.disconnect(context)
                                        },
                                        onForgetDevice = { device ->
                                            UplinkRepository.forgetDevice(context, device.address)
                                        },
                                        onStartScan = {
                                            UplinkRepository.startScan(context)
                                        },
                                        onStopScan = {
                                            UplinkRepository.stopScan(context)
                                        }
                                    )
                                }

                                AppDestination.DEVICE_DASHBOARD -> {
                                    val activeDevice = savedDevices.firstOrNull {
                                        it.address.equals(activeAddress, ignoreCase = true)
                                    }
                                    HomeScreen(
                                        device = activeDevice,
                                        connectionState = connectionState,
                                        deviceInfo = deviceInfo,
                                        telemetry = telemetry,
                                        rssi = rssi,
                                        onOpenDrawer = {
                                            scope.launch { drawerState.open() }
                                        },
                                        onNavigateFleet = {
                                            currentDestination = AppDestination.DEVICE_LIST
                                        },
                                        onReconnect = {
                                            if (activeDevice != null) {
                                                if (!UplinkRepository.hasBlePermissions(context)) {
                                                    permissionLauncher.launch(UplinkRepository.requiredPermissions())
                                                } else {
                                                    UplinkRepository.connect(
                                                        context,
                                                        activeDevice.address,
                                                        activeDevice.name,
                                                        activeDevice.deviceType
                                                    )
                                                }
                                            }
                                        },
                                        onDisconnect = {
                                            UplinkRepository.disconnect(context)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        UplinkRepository.setUiForeground(true)
        UplinkRepository.resumeLastDeviceIfSaved(this)
    }

    override fun onStop() {
        UplinkRepository.setUiForeground(false)
        super.onStop()
    }
}
