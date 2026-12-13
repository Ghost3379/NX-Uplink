package com.nx.uplink.ble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Resumes persistent BLE connection to the last active NX device after phone reboot.
 */
class BootReconnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            UplinkRepository.resumeLastDeviceIfSaved(context.applicationContext)
        }
    }
}

