package com.nx.uplink.ui.components

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * Zero-permission camera scanner for 5x5 mm PCB QR & DataMatrix codes.
 * Uses auto-zoom to focus reliably on small matte-black PCB silkscreen codes.
 */
object PcbQrScanner {
    fun scan(
        context: Context,
        onScanned: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX)
            .enableAutoZoom()
            .build()

        val scanner = GmsBarcodeScanning.getClient(context, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue?.trim()
                if (!raw.isNullOrEmpty()) {
                    onScanned(raw)
                } else {
                    onError("Code scanned but contained no text")
                }
            }
            .addOnCanceledListener {
                // User backed out of camera cleanly
            }
            .addOnFailureListener { e ->
                onError(e.localizedMessage ?: "Camera scanner unavailable — use manual entry")
            }
    }
}

