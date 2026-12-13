package com.nx.uplink.data

enum class NxDeviceType(val label: String) {
    NX_ISD("Smartwatch"),
    NX_EDGE("Dev Blade"),
    UNKNOWN("NX Device");

    companion object {
        fun fromName(name: String?): NxDeviceType {
            val upper = name?.uppercase().orEmpty()
            return when {
                upper.contains("ISD") -> NX_ISD
                upper.contains("EDGE") -> NX_EDGE
                else -> UNKNOWN
            }
        }
    }
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

data class SavedDevice(
    val address: String,
    val name: String,
    val deviceType: NxDeviceType,
    val deviceId: String? = null,
    val hwRev: String? = null,
    val fwVersion: String? = null,
    val storageName: String? = null,
    val pcbCode: String? = null,
    val pcbRegisteredAtMs: Long = 0L,
    val lastConnectedMs: Long = 0L,
    val autoReconnect: Boolean = true
)

data class ParsedPcbCode(
    val rawCode: String,
    val model: String?,
    val revision: String?,
    val unitSerial: String?
) {
    companion object {
        // Parses JLCPCB 5x5mm QR serials like "NX-ISD_v1p4_dn0001" or "NX-ISD_v1p3_0001"
        private val NX_PATTERN = Regex(
            pattern = """^([A-Za-z0-9-]+?)[_-](v\d+p\d+|v\d+\.\d+|MK\d+)[_-](?:dn)?(\d+)$""",
            option = RegexOption.IGNORE_CASE
        )

        fun parse(raw: String): ParsedPcbCode {
            val cleaned = raw.trim()
            val match = NX_PATTERN.matchEntire(cleaned)
            if (match != null) {
                val model = match.groupValues[1].uppercase()
                val rawRev = match.groupValues[2]
                val revFormatted = rawRev.replace(Regex("(?i)(v\\d+)p(\\d+)"), "$1.$2")
                val unit = "#${match.groupValues[3]}"
                return ParsedPcbCode(
                    rawCode = cleaned,
                    model = model,
                    revision = revFormatted,
                    unitSerial = unit
                )
            }
            return ParsedPcbCode(rawCode = cleaned, model = null, revision = null, unitSerial = null)
        }
    }
}

data class ScannedNxDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val deviceType: NxDeviceType,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class SensorFlags(
    val imu: Boolean = false,
    val env: Boolean = false,
    val als: Boolean = false,
    val hr: Boolean = false,
    val fuel: Boolean = false,
    val rtc: Boolean = false
) {
    val onlineCount: Int
        get() = listOf(imu, env, als, hr, fuel, rtc).count { it }
}

data class DeviceInfo(
    val deviceType: String = "NX-ISD",
    val deviceId: String = "",
    val hwRev: String = "Unknown",
    val fwVersion: String = "ISD-Core",
    val chip: String = "ESP32-S3",
    val storage: String = "Unknown",
    val sdReady: Boolean = false,
    val cpuMHz: Int = 240,
    val freeHeap: Long = 0L,
    val freePsram: Long = 0L,
    val uptimeMs: Long = 0L,
    val streamActive: Boolean = false,
    val bleActive: Boolean = true,
    val screenStandby: Boolean = false,
    val sensors: SensorFlags = SensorFlags()
)

data class TelemetrySnapshot(
    val ts: Long = 0L,
    val battPercent: Int = -1,
    val voltage: Float = 0f,
    val charging: Boolean = false,
    val usbConnected: Boolean = false,
    val temp: Float = 0f,
    val hum: Float = 0f,
    val press: Float = 0f,
    val gas: Float = 0f,
    val iaq: Int = 0,
    val lux: Float = 0f,
    val heartRate: Int = 0,
    val spo2: Int = 0,
    val roll: Float = 0f,
    val pitch: Float = 0f,
    val yaw: Float = 0f,
    val heading: Float = 0f,
    val rtcTime: String = "--:--:--",
    val rtcDate: String = "--/--/----",
    val receivedAtMs: Long = System.currentTimeMillis()
)

