package com.pos.tax.reconciliation.core.hardware.camera

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

/** Định dạng mặc định (giữ hành vi cũ của M2/M5); M6 thêm CODE-39, CODE-93, ITF, DATA_MATRIX qua [formats]. */
val DEFAULT_BARCODE_FORMATS: IntArray = intArrayOf(
    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_CODE_128, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_UPC_A
)

/** Định dạng cho nhãn serial/IMEI (M6). */
val SERIAL_BARCODE_FORMATS: IntArray = DEFAULT_BARCODE_FORMATS + intArrayOf(
    Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93, Barcode.FORMAT_ITF, Barcode.FORMAT_DATA_MATRIX
)

class BarcodeAnalyzer(
    private val formats: IntArray = DEFAULT_BARCODE_FORMATS,
    private val onBarcodeDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(formats[0], *formats.drop(1).toIntArray())
        .build()

    private val scanner = BarcodeScanning.getClient(options)
    private var lastScanTimestamp = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        val currentTime = System.currentTimeMillis()

        if (mediaImage != null && (currentTime - lastScanTimestamp >= 1000L)) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    for (barcode in barcodes) {
                        barcode.rawValue?.let { rawValue ->
                            lastScanTimestamp = currentTime
                            onBarcodeDetected(rawValue.trim())
                            return@addOnSuccessListener
                        }
                    }
                }
                .addOnFailureListener {
                    // Log scanner error
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}
