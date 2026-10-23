package com.pos.tax.reconciliation.core.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentStatus
import com.pos.tax.reconciliation.domain.model.pos.Receipt
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vẽ biên lai (dữ liệu có cấu trúc từ máy chủ) thành ảnh hoặc PDF để chia sẻ. Chưa in nhiệt.
 * Một bộ vẽ dùng chung cho cả hai định dạng: khổ rộng cố định 576px, cao theo nội dung.
 */
@Singleton
class ReceiptRenderer @Inject constructor(@ApplicationContext private val context: Context) {

    private enum class Style { NORMAL, BOLD, TITLE, SMALL, RULE }
    private enum class Align { LEFT, CENTER }

    private data class Row(
        val left: String,
        val right: String? = null,
        val style: Style = Style.NORMAL,
        val align: Align = Align.LEFT,
        val indent: Int = 0
    )

    fun toBitmap(receipt: Receipt): Bitmap {
        val laid = layout(rows(receipt))
        val bitmap = Bitmap.createBitmap(WIDTH, laid.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        laid.draw(canvas)
        return bitmap
    }

    fun writePng(receipt: Receipt, file: File) {
        val bitmap = toBitmap(receipt)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    fun writePdf(receipt: Receipt, file: File) {
        val laid = layout(rows(receipt))
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, laid.height, 1).create())
        page.canvas.drawColor(Color.WHITE)
        laid.draw(page.canvas)
        pdf.finishPage(page)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
    }

    // ---- Nội dung

    private fun rows(r: Receipt): List<Row> = buildList {
        add(Row(r.storeName, style = Style.TITLE, align = Align.CENTER))
        r.storeAddress?.let { add(Row(it, style = Style.SMALL, align = Align.CENTER)) }
        r.storePhone?.let { add(Row(context.getString(R.string.pos_receipt_phone, it), style = Style.SMALL, align = Align.CENTER)) }
        r.storeTaxCode?.let { add(Row(context.getString(R.string.pos_receipt_tax_code, it), style = Style.SMALL, align = Align.CENTER)) }
        add(Row("", style = Style.RULE))
        add(Row(context.getString(R.string.pos_receipt_title), style = Style.BOLD, align = Align.CENTER))
        add(Row(context.getString(R.string.pos_receipt_code), r.invoiceCode))
        val time = IsoDate.formatDateTime(r.completedAt ?: r.createdTime)
        if (time.isNotBlank()) add(Row(context.getString(R.string.pos_receipt_time), time))
        r.cashierName?.let { add(Row(context.getString(R.string.pos_receipt_cashier), it)) }
        r.customerName?.let { add(Row(context.getString(R.string.pos_receipt_customer), it)) }
        add(Row("", style = Style.RULE))

        r.lines.forEach { line ->
            if (line.lineType == InvoiceLineType.COMBO_CHILD) {
                add(Row("- ${line.productName} x${qty(line.quantity)}", style = Style.SMALL, indent = 1))
            } else {
                add(Row(line.productName, style = Style.BOLD))
                add(Row("${qty(line.quantity)} x ${money(line.sellingPrice)}", money(line.amount)))
                if (line.discountAmount > 0) {
                    add(Row(context.getString(R.string.pos_receipt_line_discount), "-${money(line.discountAmount)}", Style.SMALL, indent = 1))
                }
            }
            line.serial?.let { add(Row("IMEI/Serial: $it", style = Style.SMALL, indent = 1)) }
            line.warrantyEndDate?.let {
                add(Row(context.getString(R.string.pos_receipt_warranty_until, IsoDate.formatDate(it)), style = Style.SMALL, indent = 1))
            }
        }
        add(Row("", style = Style.RULE))
        add(Row(context.getString(R.string.pos_receipt_subtotal), money(r.totalAmount)))
        if (r.voucherDiscountAmount > 0) add(Row(context.getString(R.string.pos_receipt_voucher), "-${money(r.voucherDiscountAmount)}"))
        if (r.manualDiscountAmount > 0) add(Row(context.getString(R.string.pos_receipt_manual_discount), "-${money(r.manualDiscountAmount)}"))
        if (r.loyaltyDiscountAmount > 0) add(Row(context.getString(R.string.pos_receipt_loyalty), "-${money(r.loyaltyDiscountAmount)}"))
        add(Row(context.getString(R.string.pos_receipt_payable), money(r.paymentAmount), Style.BOLD))
        add(Row("", style = Style.RULE))
        r.payments.forEach { p ->
            val label = context.getString(methodRes(p.method)) +
                if (p.status != PaymentStatus.CONFIRMED) " (${context.getString(statusRes(p.status))})" else ""
            add(Row(label, money(p.amount)))
            if (p.method == PaymentMethod.CASH && p.tenderedAmount != null) {
                add(Row(context.getString(R.string.pos_cash_given_label), money(p.tenderedAmount), Style.SMALL, indent = 1))
                val change = p.changeAmount ?: 0L
                if (change > 0) add(Row(context.getString(R.string.pos_cash_return_label), money(change), Style.SMALL, indent = 1))
            }
        }
        r.footer?.takeIf { it.isNotBlank() }?.let {
            add(Row("", style = Style.RULE))
            add(Row(it, style = Style.SMALL, align = Align.CENTER))
        }
        add(Row(context.getString(R.string.pos_receipt_thanks), style = Style.BOLD, align = Align.CENTER))
    }

    private fun methodRes(m: PaymentMethod) = when (m) {
        PaymentMethod.CASH -> R.string.pos_method_cash
        PaymentMethod.VIETQR -> R.string.pos_method_vietqr
        PaymentMethod.BANK_TRANSFER -> R.string.pos_method_bank_transfer
        PaymentMethod.CARD -> R.string.pos_method_card
        PaymentMethod.E_WALLET -> R.string.pos_method_e_wallet
    }

    private fun statusRes(s: PaymentStatus) = when (s) {
        PaymentStatus.PENDING -> R.string.pos_pay_status_pending
        PaymentStatus.CONFIRMED -> R.string.pos_pay_status_confirmed
        PaymentStatus.CANCELLED -> R.string.pos_pay_status_cancelled
        PaymentStatus.EXPIRED -> R.string.pos_pay_status_expired
        PaymentStatus.REFUNDED -> R.string.pos_pay_status_refunded
    }

    // ---- Vẽ

    private class Laid(val height: Int, val draw: (Canvas) -> Unit)

    private fun paintFor(style: Style) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = when (style) {
            Style.TITLE -> 34f
            Style.SMALL -> 21f
            else -> 25f
        }
        typeface = if (style == Style.BOLD || style == Style.TITLE) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(rows: List<Row>): Laid {
        class Item(val y: Int, val row: Row, val left: StaticLayout?, val right: StaticLayout?, val rightX: Float)

        val items = ArrayList<Item>()
        var y = MARGIN
        rows.forEach { row ->
            if (row.style == Style.RULE) {
                items += Item(y, row, null, null, 0f)
                y += RULE_GAP * 2
                return@forEach
            }
            val paint = paintFor(row.style)
            val inner = WIDTH - MARGIN * 2 - row.indent * INDENT
            val rightLayout = row.right?.let { text ->
                StaticLayout.Builder.obtain(text, 0, text.length, paint, inner)
                    .setAlignment(Layout.Alignment.ALIGN_OPPOSITE).build()
            }
            val rightWidth = rightLayout?.let { l -> (0 until l.lineCount).maxOf { l.getLineWidth(it) } } ?: 0f
            val leftWidth = if (rightLayout != null) (inner - rightWidth - GAP).toInt().coerceAtLeast(inner / 3) else inner
            val alignment = if (row.align == Align.CENTER) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            val leftLayout = StaticLayout.Builder.obtain(row.left, 0, row.left.length, paint, leftWidth)
                .setAlignment(alignment).build()
            items += Item(y, row, leftLayout, rightLayout, (WIDTH - MARGIN - inner + row.indent * 0).toFloat())
            y += maxOf(leftLayout.height, rightLayout?.height ?: 0) + LINE_GAP
        }
        val total = y + MARGIN

        return Laid(total) { canvas ->
            val rule = Paint().apply { color = Color.BLACK; strokeWidth = 2f; pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 6f), 0f) }
            items.forEach { item ->
                if (item.row.style == Style.RULE) {
                    val ry = (item.y + RULE_GAP).toFloat()
                    canvas.drawLine(MARGIN.toFloat(), ry, (WIDTH - MARGIN).toFloat(), ry, rule)
                    return@forEach
                }
                val x = (MARGIN + item.row.indent * INDENT).toFloat()
                canvas.save()
                canvas.translate(x, item.y.toFloat())
                item.left?.draw(canvas)
                canvas.restore()
                item.right?.let { r ->
                    canvas.save()
                    canvas.translate(x, item.y.toFloat())
                    r.draw(canvas)
                    canvas.restore()
                }
            }
        }
    }

    private companion object {
        const val WIDTH = 576
        const val MARGIN = 24
        const val INDENT = 20
        const val GAP = 12
        const val LINE_GAP = 6
        const val RULE_GAP = 8

        private val moneyFormat = DecimalFormat(
            "#,##0",
            DecimalFormatSymbols(Locale("vi", "VN")).apply { groupingSeparator = '.'; decimalSeparator = ',' }
        )

        fun money(amount: Long): String = "${moneyFormat.format(amount)} đ"

        fun qty(value: Double): String =
            BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }
}
