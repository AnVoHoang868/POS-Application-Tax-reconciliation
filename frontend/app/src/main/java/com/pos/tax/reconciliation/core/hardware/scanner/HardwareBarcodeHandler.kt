package com.pos.tax.reconciliation.core.hardware.scanner

import android.view.KeyEvent

/**
 * Xử lý máy quét mã vạch gắn ngoài (qua cổng USB OTG hoặc Bluetooth HID).
 * Máy quét phần cứng hoạt động như bàn phím gõ nhanh các ký tự và kết thúc bằng phím ENTER.
 */
class HardwareBarcodeHandler {

    private val barcodeBuffer = StringBuilder()
    private var lastKeyTimestamp = 0L

    fun onKeyEvent(event: KeyEvent, onBarcodeScanned: (String) -> Unit): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false

        val currentTime = System.currentTimeMillis()
        if (currentTime - lastKeyTimestamp > 100L && barcodeBuffer.isNotEmpty()) {
            barcodeBuffer.clear()
        }
        lastKeyTimestamp = currentTime

        if (event.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (barcodeBuffer.isNotEmpty()) {
                val barcode = barcodeBuffer.toString().trim()
                barcodeBuffer.clear()
                onBarcodeScanned(barcode)
                return true
            }
        } else {
            val unicodeChar = event.unicodeChar
            if (unicodeChar > 0) {
                barcodeBuffer.append(unicodeChar.toChar())
                return true
            }
        }
        return false
    }
}
