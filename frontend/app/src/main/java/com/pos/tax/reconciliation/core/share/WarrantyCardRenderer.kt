package com.pos.tax.reconciliation.core.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vẽ ảnh thông tin bảo hành từ `WarrantyItem` đã tải (BR-M6-22). Luôn nền sáng, khổ dọc 720px. Có tên khách; KHÔNG có
 * SĐT, giá, tồn, thanh toán. Không in "hóa đơn điện tử". Trạng thái và số ngày lấy từ máy chủ, không tính lại.
 */
@Singleton
class WarrantyCardRenderer @Inject constructor(@ApplicationContext private val context: Context) {

    fun writePng(item: WarrantyItem, options: WarrantyShareOptions, file: File) {
        val bitmap = toBitmap(item, options)
        try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    fun toBitmap(item: WarrantyItem, options: WarrantyShareOptions): Bitmap {
        val lines = content(item, options)
        val painter = Painter(WIDTH, PADDING)
        lines.forEach { painter.measure(it) }
        val bitmap = Bitmap.createBitmap(WIDTH, (painter.height + PADDING).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        painter.draw(canvas)
        return bitmap
    }

    private data class Line(val label: String?, val text: String, val kind: Kind = Kind.Value, val color: Int = Color.BLACK)
    private enum class Kind { Title, Store, Rule, Value, Status, Muted }

    private fun content(item: WarrantyItem, options: WarrantyShareOptions): List<Line> = buildList {
        options.storeName?.takeIf { it.isNotBlank() }?.let { add(Line(null, it, Kind.Store)) }
        add(Line(null, context.getString(R.string.m6_share_card_title), Kind.Title))
        add(Line(null, "", Kind.Rule))
        add(Line(context.getString(R.string.m6_detail_product), item.productName))
        item.comboParentProductName?.let { add(Line(null, context.getString(R.string.m6_detail_combo, it), Kind.Muted)) }
        add(Line(context.getString(R.string.m6_detail_serial), item.serial))
        add(Line(context.getString(R.string.m6_detail_bought), warrantyDate(item.soldAt)))
        val end = warrantyDate(item.warrantyEndDate)
        add(Line(context.getString(R.string.m6_detail_expires), if (end.isEmpty()) context.getString(R.string.m6_status_no_warranty) else context.getString(R.string.m6_detail_expiry_value, end)))
        add(Line(context.getString(R.string.m6_detail_warranty_days), if (item.warrantyDays > 0) context.getString(R.string.m6_detail_days_value, item.warrantyDays) else context.getString(R.string.m6_detail_none)))
        add(Line(null, "", Kind.Rule))
        add(Line(context.getString(R.string.m6_detail_invoice), item.invoiceCode))
        val customer = item.customer?.name ?: context.getString(R.string.m6_customer_walkin)
        add(Line(context.getString(R.string.m6_detail_section_customer), customer))
        add(Line(null, "", Kind.Rule))
        add(Line(null, statusLabel(item.status), Kind.Status, statusColor(item.status, options.colors)))
        // Ngày/giờ của DỮ LIỆU đã tải (không phải "hôm nay"); làm mới thất bại thì ghi rõ "lúc xem".
        val asOf = VnDate.fromMillis(options.asOfMillis).toDisplay()
        daysLabel(item)?.let { days ->
            val line = if (options.viewedOnly) {
                context.getString(R.string.m6_share_status_viewed, asOf + " " + VnTime.formatTime(IsoDate.fromMillis(options.asOfMillis)), days)
            } else context.getString(R.string.m6_share_status_as_of, asOf, days)
            add(Line(null, line, Kind.Muted))
        }
        add(Line(null, context.getString(R.string.m6_share_footer), Kind.Muted))
    }

    private fun statusLabel(s: WarrantyStatus): String = context.getString(
        when (s) {
            WarrantyStatus.ACTIVE -> R.string.m6_status_active
            WarrantyStatus.EXPIRING -> R.string.m6_status_expiring
            WarrantyStatus.EXPIRED -> R.string.m6_status_expired
            WarrantyStatus.RETURNED -> R.string.m6_status_returned
            WarrantyStatus.NO_WARRANTY -> R.string.m6_status_no_warranty
        }
    )

    private fun statusColor(s: WarrantyStatus, c: WarrantyShareColors): Int = when (s) {
        WarrantyStatus.ACTIVE -> c.active
        WarrantyStatus.EXPIRING -> c.expiring
        WarrantyStatus.RETURNED -> c.returned
        WarrantyStatus.EXPIRED, WarrantyStatus.NO_WARRANTY -> c.neutral
    }

    private fun daysLabel(item: WarrantyItem): String? = daysText(item)?.let {
        when (it) {
            is DaysText.Left -> context.getString(R.string.m6_days_left, it.days)
            DaysText.LeftOne -> context.getString(R.string.m6_days_left_one)
            DaysText.Today -> context.getString(R.string.m6_days_left_today)
            is DaysText.Overdue -> context.getString(R.string.m6_days_overdue, it.days)
            DaysText.Returned -> context.getString(R.string.m6_status_returned)
            DaysText.NoWarranty -> context.getString(R.string.m6_status_no_warranty)
        }
    }

    /** Đo chiều cao rồi vẽ; mỗi dòng nhãn/giá trị gồm nhãn nhỏ phía trên và giá trị ngắt dòng bên dưới. */
    private inner class Painter(private val width: Int, private val pad: Float) {
        private val title = paint(40f, true)
        private val store = paint(30f, false)
        private val label = paint(24f, false, Color.DKGRAY)
        private val value = paint(32f, true)
        private val muted = paint(26f, false, Color.DKGRAY)
        private val rule = Paint().apply { color = Color.LTGRAY; strokeWidth = 2f }
        private val items = ArrayList<Pair<Line, List<StaticLayout>>>()
        var height = pad
            private set

        private fun paint(size: Float, bold: Boolean, color: Int = Color.BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        private fun layout(text: String, p: TextPaint, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, p, (width - pad * 2).toInt())
                .setAlignment(align).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()

        fun measure(line: Line) {
            val layouts = when (line.kind) {
                Kind.Rule -> emptyList()
                Kind.Title -> listOf(layout(line.text, title, Layout.Alignment.ALIGN_CENTER))
                Kind.Store -> listOf(layout(line.text, store, Layout.Alignment.ALIGN_CENTER))
                Kind.Muted -> listOf(layout(line.text, muted))
                Kind.Status -> listOf(layout(line.text, paint(40f, true, line.color), Layout.Alignment.ALIGN_CENTER))
                Kind.Value -> listOfNotNull(line.label?.let { layout(it, label) }, layout(line.text, value))
            }
            items += line to layouts
            height += if (line.kind == Kind.Rule) 28f else layouts.sumOf { it.height.toDouble() }.toFloat() + 14f
        }

        fun draw(canvas: Canvas) {
            var y = pad
            items.forEach { (line, layouts) ->
                if (line.kind == Kind.Rule) {
                    canvas.drawLine(pad, y + 6f, width - pad, y + 6f, rule)
                    y += 28f
                } else {
                    layouts.forEach { l ->
                        canvas.save(); canvas.translate(pad, y); l.draw(canvas); canvas.restore()
                        y += l.height
                    }
                    y += 14f
                }
            }
        }
    }

    companion object {
        private const val WIDTH = 720
        private const val PADDING = 40f
    }
}
