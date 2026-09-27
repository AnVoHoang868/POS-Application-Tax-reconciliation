package com.pos.tax.reconciliation.core.hardware.printer

import android.content.Context
import java.io.ByteArrayOutputStream
import java.text.DecimalFormat

class ThermalReceiptBuilder(private val is80mm: Boolean = true) {

    private val stream = ByteArrayOutputStream()
    private val formatter = DecimalFormat("#,###")

    private val ESC: Byte = 0x1B
    private val GS: Byte = 0x1D
    private val CMD_INIT = byteArrayOf(ESC, '@'.code.toByte())
    private val CMD_ALIGN_LEFT = byteArrayOf(ESC, 'a'.code.toByte(), 0)
    private val CMD_ALIGN_CENTER = byteArrayOf(ESC, 'a'.code.toByte(), 1)
    private val CMD_ALIGN_RIGHT = byteArrayOf(ESC, 'a'.code.toByte(), 2)
    private val CMD_BOLD_ON = byteArrayOf(ESC, 'E'.code.toByte(), 1)
    private val CMD_BOLD_OFF = byteArrayOf(ESC, 'E'.code.toByte(), 0)
    private val CMD_FEED_CUT = byteArrayOf(GS, 'V'.code.toByte(), 66, 3)

    fun initialize(): ThermalReceiptBuilder {
        stream.write(CMD_INIT)
        return this
    }

    fun addHeader(storeName: String, address: String, phone: String): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write(CMD_BOLD_ON)
        stream.write("${storeName.uppercase()}\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Đ/c: $address\n".toByteArray(Charsets.UTF_8))
        stream.write("Hotline: $phone\n".toByteArray(Charsets.UTF_8))
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addInvoiceTitle(invoiceCode: String, dateStr: String): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write(CMD_BOLD_ON)
        stream.write("HÓA ĐƠN BÁN HÀNG\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Số: $invoiceCode | Ngày: $dateStr\n".toByteArray(Charsets.UTF_8))
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addLineItem(name: String, quantity: Int, price: Long, serial: String? = null): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_LEFT)
        stream.write("$name\n".toByteArray(Charsets.UTF_8))
        if (!serial.isNullOrBlank()) {
            stream.write("  S/N: $serial\n".toByteArray(Charsets.UTF_8))
        }
        val subtotal = quantity * price
        val line = "  $quantity x ${formatter.format(price)} = ${formatter.format(subtotal)} đ\n"
        stream.write(line.toByteArray(Charsets.UTF_8))
        return this
    }

    fun addTotal(total: Long, discount: Long, paymentMethod: String): ThermalReceiptBuilder {
        stream.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_ALIGN_RIGHT)
        if (discount > 0) {
            stream.write("Giảm giá: -${formatter.format(discount)} đ\n".toByteArray(Charsets.UTF_8))
        }
        stream.write(CMD_BOLD_ON)
        stream.write("TỔNG THANH TOÁN: ${formatter.format(total - discount)} đ\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_BOLD_OFF)
        stream.write("Hình thức: $paymentMethod\n".toByteArray(Charsets.UTF_8))
        return this
    }

    fun addFooter(): ThermalReceiptBuilder {
        stream.write(CMD_ALIGN_CENTER)
        stream.write("\nCảm ơn quý khách & Hẹn gặp lại!\n".toByteArray(Charsets.UTF_8))
        stream.write("Hóa đơn khởi tạo từ hệ thống POS chuẩn thuế\n\n\n".toByteArray(Charsets.UTF_8))
        stream.write(CMD_FEED_CUT)
        return this
    }

    fun build(): ByteArray = stream.toByteArray()
}

class EscPosPrinter(private val context: Context) {
    suspend fun printBytes(data: ByteArray): Boolean {
        // Mock print logic or Bluetooth SPP/USB connection
        return true
    }
}
