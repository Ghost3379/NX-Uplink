package com.nx.uplink.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight, zero-dependency registry of real paired NX hardware devices.
 */
class DeviceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadDevices(): List<SavedDevice> {
        val raw = prefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val address = obj.optString("address", "").trim()
                    if (address.isEmpty()) continue
                    add(
                        SavedDevice(
                            address = address,
                            name = obj.optString("name", "NX-ISD"),
                            deviceType = runCatching {
                                NxDeviceType.valueOf(obj.optString("deviceType", NxDeviceType.NX_ISD.name))
                            }.getOrDefault(NxDeviceType.NX_ISD),
                            deviceId = obj.optString("deviceId").takeIf { it.isNotBlank() },
                            hwRev = obj.optString("hwRev").takeIf { it.isNotBlank() },
                            fwVersion = obj.optString("fwVersion").takeIf { it.isNotBlank() },
                            storageName = obj.optString("storageName").takeIf { it.isNotBlank() },
                            pcbCode = obj.optString("pcbCode").takeIf { it.isNotBlank() },
                            pcbRegisteredAtMs = obj.optLong("pcbRegisteredAtMs", 0L),
                            lastConnectedMs = obj.optLong("lastConnectedMs", 0L),
                            autoReconnect = obj.optBoolean("autoReconnect", true)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDevices(devices: List<SavedDevice>) {
        val arr = JSONArray()
        for (d in devices) {
            val obj = JSONObject().apply {
                put("address", d.address)
                put("name", d.name)
                put("deviceType", d.deviceType.name)
                if (d.deviceId != null) put("deviceId", d.deviceId)
                if (d.hwRev != null) put("hwRev", d.hwRev)
                if (d.fwVersion != null) put("fwVersion", d.fwVersion)
                if (d.storageName != null) put("storageName", d.storageName)
                if (d.pcbCode != null) put("pcbCode", d.pcbCode)
                put("pcbRegisteredAtMs", d.pcbRegisteredAtMs)
                put("lastConnectedMs", d.lastConnectedMs)
                put("autoReconnect", d.autoReconnect)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_DEVICES, arr.toString()).apply()
    }

    fun upsertDevice(device: SavedDevice): List<SavedDevice> {
        val existing = loadDevices().toMutableList()
        val idx = existing.indexOfFirst { it.address.equals(device.address, ignoreCase = true) }
        if (idx >= 0) {
            val prev = existing[idx]
            existing[idx] = prev.copy(
                name = device.name.ifBlank { prev.name },
                deviceType = if (device.deviceType != NxDeviceType.UNKNOWN) device.deviceType else prev.deviceType,
                deviceId = device.deviceId ?: prev.deviceId,
                hwRev = device.hwRev ?: prev.hwRev,
                fwVersion = device.fwVersion ?: prev.fwVersion,
                storageName = device.storageName ?: prev.storageName,
                pcbCode = device.pcbCode ?: prev.pcbCode,
                pcbRegisteredAtMs = if (device.pcbRegisteredAtMs > 0L) device.pcbRegisteredAtMs else prev.pcbRegisteredAtMs,
                lastConnectedMs = if (device.lastConnectedMs > 0L) device.lastConnectedMs else prev.lastConnectedMs,
                autoReconnect = device.autoReconnect
            )
        } else {
            existing.add(0, device)
        }
        saveDevices(existing)
        return existing
    }

    fun updatePcbCode(address: String, pcbCode: String?): List<SavedDevice> {
        val existing = loadDevices().toMutableList()
        val idx = existing.indexOfFirst { it.address.equals(address, ignoreCase = true) }
        if (idx >= 0) {
            val prev = existing[idx]
            val cleaned = pcbCode?.trim()?.takeIf { it.isNotBlank() }
            existing[idx] = prev.copy(
                pcbCode = cleaned,
                pcbRegisteredAtMs = if (cleaned != null) System.currentTimeMillis() else 0L
            )
            saveDevices(existing)
        }
        return existing
    }

    fun removeDevice(address: String): List<SavedDevice> {
        val updated = loadDevices().filterNot { it.address.equals(address, ignoreCase = true) }
        saveDevices(updated)
        if (getActiveAddress()?.equals(address, ignoreCase = true) == true) {
            setActiveAddress(null)
        }
        return updated
    }

    fun getActiveAddress(): String? = prefs.getString(KEY_ACTIVE_ADDRESS, null)

    fun setActiveAddress(address: String?) {
        prefs.edit().apply {
            if (address == null) remove(KEY_ACTIVE_ADDRESS) else putString(KEY_ACTIVE_ADDRESS, address)
        }.apply()
    }

    companion object {
        private const val PREFS_NAME = "nx_uplink_devices"
        private const val KEY_DEVICES = "saved_devices_json"
        private const val KEY_ACTIVE_ADDRESS = "active_device_address"
    }
}

