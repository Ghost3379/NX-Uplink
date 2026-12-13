package com.nx.uplink.ble

import com.nx.uplink.data.DeviceInfo
import com.nx.uplink.data.SensorFlags
import com.nx.uplink.data.TelemetrySnapshot
import org.json.JSONObject
import java.util.TimeZone
import java.util.UUID

sealed class UplinkPacket {
    data class Info(val info: DeviceInfo) : UplinkPacket()
    data class Telemetry(val snapshot: TelemetrySnapshot) : UplinkPacket()
    data class RtcSynced(val synced: Boolean, val rtcTime: String, val rtcDate: String) : UplinkPacket()
    data class Pong(val deviceMs: Long, val deviceId: String?) : UplinkPacket()
    data class Ack(val cmd: String, val raw: JSONObject) : UplinkPacket()
}

object UplinkProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("8e7f1a01-2b3c-4d5e-9f01-0123456789ab")
    val TELEMETRY_CHAR_UUID: UUID = UUID.fromString("8e7f1a02-2b3c-4d5e-9f01-0123456789ab")
    val COMMAND_CHAR_UUID: UUID = UUID.fromString("8e7f1a03-2b3c-4d5e-9f01-0123456789ab")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Command builders
    fun cmdSysInfo(): String = "sys.info"
    fun cmdSysSensors(): String = "sys.sensors"
    fun cmdPing(): String = "ping"
    fun cmdStreamStart(rateHz: Int = 1): List<String> = listOf("stream.rate=$rateHz", "stream.start")
    fun cmdStreamStop(): String = "stream.stop"
    fun cmdNpmPower(on: Boolean): String = "npm.power=${if (on) 1 else 0}"
    fun cmdNpmPattern(pattern: String): String = "npm.pattern=$pattern"
    fun cmdBuzzerEnable(on: Boolean): String = "buzzer.enable=${if (on) 1 else 0}"

    /**
     * Builds an rtc.sync command containing Unix UTC epoch + local timezone offset in seconds,
     * so the watch displays accurate local wall-clock time.
     */
    fun cmdRtcSyncNow(): String {
        val nowMs = System.currentTimeMillis()
        val epochSec = nowMs / 1000L
        val tzOffsetSec = TimeZone.getDefault().getOffset(nowMs) / 1000L
        return "rtc.sync=$epochSec,$tzOffsetSec"
    }

    fun parseLine(line: String): UplinkPacket? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        return try {
            val json = JSONObject(trimmed)
            val status = json.optString("status", "")
            val cmd = json.optString("cmd", "")

            when {
                status == "PONG" -> {
                    UplinkPacket.Pong(
                        deviceMs = json.optLong("ms", 0L),
                        deviceId = json.optString("deviceId").takeIf { it.isNotBlank() }
                    )
                }

                cmd == "sys.info" -> {
                    val sensorsObj = json.optJSONObject("sensors")
                    val flags = SensorFlags(
                        imu = sensorsObj?.optBoolean("imu", false) ?: false,
                        env = sensorsObj?.optBoolean("env", false) ?: false,
                        als = sensorsObj?.optBoolean("als", false) ?: false,
                        hr = sensorsObj?.optBoolean("hr", false) ?: false,
                        fuel = sensorsObj?.optBoolean("fuel", false) ?: false,
                        rtc = sensorsObj?.optBoolean("rtc", false) ?: false
                    )
                    UplinkPacket.Info(
                        DeviceInfo(
                            deviceType = json.optString("deviceType", "NX-ISD"),
                            deviceId = json.optString("deviceId", ""),
                            hwRev = json.optString("hwRev", "Unknown"),
                            fwVersion = json.optString("fwVersion", "ISD-Core"),
                            chip = json.optString("chip", "ESP32-S3"),
                            storage = json.optString("storage", "NAND"),
                            sdReady = json.optBoolean("sdReady", false),
                            cpuMHz = json.optInt("cpuMHz", 240),
                            freeHeap = json.optLong("freeHeap", 0L),
                            freePsram = json.optLong("freePsram", 0L),
                            uptimeMs = json.optLong("uptimeMs", 0L),
                            streamActive = json.optBoolean("stream", false),
                            bleActive = json.optBoolean("ble", true),
                            screenStandby = json.optBoolean("screenStandby", false),
                            sensors = flags
                        )
                    )
                }

                cmd == "rtc.sync" -> {
                    UplinkPacket.RtcSynced(
                        synced = json.optBoolean("synced", true),
                        rtcTime = json.optString("rtcTime", "--:--:--"),
                        rtcDate = json.optString("rtcDate", "--/--/----")
                    )
                }

                cmd == "sys.sensors" || (json.has("ts") && json.has("batt")) -> {
                    UplinkPacket.Telemetry(
                        TelemetrySnapshot(
                            ts = json.optLong("ts", 0L),
                            battPercent = json.optDouble("batt", -1.0).toInt(),
                            voltage = json.optDouble("voltage", 0.0).toFloat(),
                            charging = json.optBoolean("charging", false),
                            usbConnected = json.optBoolean("usb", false),
                            temp = json.optDouble("temp", 0.0).toFloat(),
                            hum = json.optDouble("hum", 0.0).toFloat(),
                            press = json.optDouble("press", 0.0).toFloat(),
                            gas = json.optDouble("gas", 0.0).toFloat(),
                            iaq = json.optInt("iaq", 0),
                            lux = json.optDouble("lux", 0.0).toFloat(),
                            heartRate = json.optDouble("hr", 0.0).toInt(),
                            spo2 = json.optDouble("spo2", 0.0).toInt(),
                            roll = json.optDouble("roll", 0.0).toFloat(),
                            pitch = json.optDouble("pitch", 0.0).toFloat(),
                            yaw = json.optDouble("yaw", 0.0).toFloat(),
                            heading = json.optDouble("heading", json.optDouble("yaw", 0.0)).toFloat(),
                            rtcTime = json.optString("rtcTime", "--:--:--"),
                            rtcDate = json.optString("rtcDate", "--/--/----"),
                            receivedAtMs = System.currentTimeMillis()
                        )
                    )
                }

                status == "ACK" -> UplinkPacket.Ack(cmd = cmd, raw = json)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}

