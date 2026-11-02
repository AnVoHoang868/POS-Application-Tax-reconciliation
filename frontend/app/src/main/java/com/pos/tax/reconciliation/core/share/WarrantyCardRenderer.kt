package com.pos.tax.reconciliation.core.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Số đo của ảnh chia sẻ (px, khổ dọc 720). Gom một chỗ, không rải số rời trong hàm vẽ. */
internal object Px {
    const val WIDTH = 720
    const val PADDING = 40f
    const val CONTENT = (WIDTH - 2 * PADDING).toInt()
    const val COLUMN_GAP = 32f
    const val LABEL_GAP = 4f
    const val PILL_PAD_X = 32
    const val PILL_PAD_Y = 14f

    const val SIZE_STORE = 28f
    const val SIZE_TITLE = 36f
    const val SIZE_LABEL = 22f
    const val SIZE_MUTED = 24f
    const val SIZE_NAME = 32f
    const val SIZE_SERIAL = 40f
    const val SIZE_CELL = 28f
    const val SIZE_PILL = 36f

    const val GAP_STORE = 8f
    const val GAP_TITLE = 24f
    const val GAP_AS_OF = 12f
    const val GAP_BEFORE_RULE = 20f
    const val GAP_COMBO = 4f
    const val GAP_FIELD = 16f
    const val GAP_BLOCK = 24f
    const val RULE_WIDTH = 2f
    const val RULE_AFTER = 24f
}

/** Một ô nhãn-trên-giá-trị của lưới 2 cột. */
internal class ShareCell(val label: String, val value: String)

/**
 * Nội dung chữ của ảnh (đã dịch, chưa vẽ). Tách khỏi phần vẽ để kiểm thử "không SĐT, không giá" mà không cần Canvas.
 * [asOfLine] null khi trạng thái không có số ngày để nói thêm (NO_WARRANTY lúc dữ liệu mới), tránh lặp pill + ô hạn.
 */
internal class ShareContent(
    val store: String?,
    val title: String,
    val statusText: String,
    val asOfLine: String?,
    val productLabel: String,
    val product: String,
    val combo: String?,
    val serialLabel: String,
    val serial: String,
    val cells: List<ShareCell>,
    val customerLabel: String,
    val customer: String,
    val footer: String
) {
    /** Mọi chuỗi sẽ xuất hiện trên ảnh. */
    fun allTexts(): List<String> =
        listOfNotNull(store, title, statusText, asOfLine, productLabel, product, combo, serialLabel, serial) +
            cells.flatMap { listOf(it.label, it.value) } + listOf(customerLabel, customer, footer)
}

/**
 * Vẽ ảnh thông tin bảo hành từ `WarrantyItem` đã tải (BR-M6-22). Luôn nền sáng, khổ dọc 720px. Có tên khách; KHÔNG có
 * SĐT, giá, tồn, thanh toán. Không in "hóa đơn điện tử". Trạng thái và số ngày lấy từ máy chủ, không tính lại.
 *
 * Bố cục (cùng tập thông tin, chỉ sắp lại): cửa hàng (nếu [WarrantyShareOptions.storeName] có), tiêu đề, TRẠNG THÁI dạng
 * pill lên đầu + dòng "tại ngày", sản phẩm và serial nổi bật, lưới 2 cột (ngày mua, ngày hết hạn, số ngày bảo hành,
 * mã hóa đơn), khách, một dòng chân ảnh.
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
        val fonts = Fonts(context)
        val content = content(item, options)
        // Hai lượt: đo (canvas = null) để biết chiều cao, rồi vẽ thật.
        val height = Frame(null, fonts, options.colors).also { draw(it, item, options, content) }.y + Px.PADDING
        val bitmap = Bitmap.createBitmap(Px.WIDTH, height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(options.colors.background)
        Frame(canvas, fonts, options.colors).also { draw(it, item, options, content) }
        return bitmap
    }

    internal fun content(item: WarrantyItem, options: WarrantyShareOptions): ShareContent {
        val end = warrantyDate(item.warrantyEndDate)
        return ShareContent(
            store = options.storeName?.takeIf { it.isNotBlank() },
            title = context.getString(R.string.m6_share_card_title),
            statusText = statusLabel(item.status),
            asOfLine = asOfLine(item, options),
            productLabel = context.getString(R.string.m6_detail_product),
            product = item.productName,
            combo = item.comboParentProductName?.let { context.getString(R.string.m6_detail_combo, it) },
            serialLabel = context.getString(R.string.m6_detail_serial),
            serial = item.serial,
            cells = listOf(
                ShareCell(context.getString(R.string.m6_detail_bought), warrantyDate(item.soldAt)),
                ShareCell(
                    context.getString(R.string.m6_detail_expires),
                    if (end.isEmpty()) context.getString(R.string.m6_status_no_warranty) else context.getString(R.string.m6_detail_expiry_value, end)
                ),
                ShareCell(
                    context.getString(R.string.m6_detail_warranty_days),
                    if (item.warrantyDays > 0) context.getString(R.string.m6_detail_days_value, item.warrantyDays) else context.getString(R.string.m6_detail_none)
                ),
                ShareCell(context.getString(R.string.m6_detail_invoice), item.invoiceCode)
            ),
            customerLabel = context.getString(R.string.m6_detail_section_customer),
            customer = item.customer?.name ?: context.getString(R.string.m6_customer_walkin),
            footer = context.getString(R.string.m6_share_footer)
        )
    }

    /**
     * Dòng ngày/giờ của DỮ LIỆU đã tải (không phải "hôm nay"); làm mới thất bại thì ghi rõ "lúc xem" (AC-M6-75).
     * NO_WARRANTY với dữ liệu mới: bỏ dòng vì pill và ô "Ngày hết hạn" đã nói "Không có hạn bảo hành".
     */
    private fun asOfLine(item: WarrantyItem, options: WarrantyShareOptions): String? {
        val days = daysLabel(item) ?: return null
        if (item.status == WarrantyStatus.NO_WARRANTY && !options.viewedOnly) return null
        val asOf = VnDate.fromMillis(options.asOfMillis).toDisplay()
        return if (options.viewedOnly) {
            context.getString(R.string.m6_share_status_viewed, asOf + " " + VnTime.formatTime(IsoDate.fromMillis(options.asOfMillis)), days)
        } else context.getString(R.string.m6_share_status_as_of, asOf, days)
    }

    private fun draw(f: Frame, item: WarrantyItem, options: WarrantyShareOptions, content: ShareContent) {
        drawHeader(f, item, options, content)
        drawProduct(f, content)
        drawGrid(f, content)
        drawCustomer(f, content)
    }

    private fun drawHeader(f: Frame, item: WarrantyItem, options: WarrantyShareOptions, content: ShareContent) {
        val c = options.colors
        content.store?.let { f.text(it, f.store, center = true); f.gap(Px.GAP_STORE) }
        f.text(content.title, f.title, center = true)
        f.gap(Px.GAP_TITLE)
        f.pill(content.statusText, statusColor(item.status, c), statusContainer(item.status, c))
        content.asOfLine?.let { f.gap(Px.GAP_AS_OF); f.text(it, f.muted, center = true) }
        f.gap(Px.GAP_BEFORE_RULE)
        f.rule()
    }

    private fun drawProduct(f: Frame, content: ShareContent) {
        f.text(content.productLabel, f.label)
        f.text(content.product, f.name)
        content.combo?.let { f.gap(Px.GAP_COMBO); f.text(it, f.muted) }
        f.gap(Px.GAP_FIELD)
        f.text(content.serialLabel, f.label)
        f.text(content.serial, f.serial)
        f.gap(Px.GAP_BLOCK)
    }

    private fun drawGrid(f: Frame, content: ShareContent) {
        f.cells(content.cells[0], content.cells[1])
        f.gap(Px.GAP_FIELD)
        f.cells(content.cells[2], content.cells[3])
        f.gap(Px.GAP_BEFORE_RULE)
        f.rule()
    }

    private fun drawCustomer(f: Frame, content: ShareContent) {
        f.text(content.customerLabel, f.label)
        f.text(content.customer, f.name)
        f.gap(Px.GAP_BLOCK)
        f.text(content.footer, f.muted, center = true)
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

    private fun statusContainer(s: WarrantyStatus, c: WarrantyShareColors): Int = when (s) {
        WarrantyStatus.ACTIVE -> c.activeContainer
        WarrantyStatus.EXPIRING -> c.expiringContainer
        WarrantyStatus.RETURNED -> c.returnedContainer
        WarrantyStatus.EXPIRED, WarrantyStatus.NO_WARRANTY -> c.neutralContainer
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

    /** Font Inter (có sẵn trong res/font); nạp lỗi thì dùng font hệ thống. */
    private class Fonts(context: Context) {
        val regular: Typeface = load(context, R.font.inter_regular, Typeface.DEFAULT)
        val bold: Typeface = load(context, R.font.inter_bold, Typeface.DEFAULT_BOLD)

        private fun load(context: Context, id: Int, fallback: Typeface): Typeface =
            runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: fallback
    }

    /** Con trỏ dọc: vẽ lên [canvas] (null = chỉ đo). Mọi nội dung rộng [Px.CONTENT], tự ngắt dòng theo ký tự. */
    private class Frame(private val canvas: Canvas?, private val fonts: Fonts, private val colors: WarrantyShareColors) {
        var y = Px.PADDING
            private set

        private fun paint(size: Float, bold: Boolean, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) fonts.bold else fonts.regular
        }

        val store = paint(Px.SIZE_STORE, false, colors.muted)
        val title = paint(Px.SIZE_TITLE, true, colors.ink)
        val label = paint(Px.SIZE_LABEL, false, colors.muted)
        val muted = paint(Px.SIZE_MUTED, false, colors.muted)
        val name = paint(Px.SIZE_NAME, true, colors.ink)
        val serial = paint(Px.SIZE_SERIAL, true, colors.ink)
        private val cellValue = paint(Px.SIZE_CELL, true, colors.ink)
        private val pillText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Px.SIZE_PILL; typeface = fonts.bold }
        private val rulePaint = Paint().apply { color = colors.rule; strokeWidth = Px.RULE_WIDTH }
        private val pillFill = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun layout(text: String, p: TextPaint, width: Int, center: Boolean): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, p, width)
                .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()

        fun gap(h: Float) { y += h }

        fun text(text: String, p: TextPaint, center: Boolean = false) {
            val l = layout(text, p, Px.CONTENT, center)
            drawLayout(l, Px.PADDING, y)
            y += l.height
        }

        fun rule() {
            canvas?.drawLine(Px.PADDING, y + 1f, Px.WIDTH - Px.PADDING, y + 1f, rulePaint)
            y += Px.RULE_WIDTH + Px.RULE_AFTER
        }

        /** Pill trạng thái: nền tonal sáng, chữ đậm màu tông; nhãn dài tự xuống dòng trong pill. */
        fun pill(text: String, content: Int, container: Int) {
            pillText.color = content
            val l = layout(text, pillText, Px.CONTENT - Px.PILL_PAD_X * 2, true)
            var widest = 0f
            for (i in 0 until l.lineCount) widest = maxOf(widest, l.getLineWidth(i))
            val w = widest + Px.PILL_PAD_X * 2
            val h = l.height + Px.PILL_PAD_Y * 2
            val left = (Px.WIDTH - w) / 2f
            canvas?.let {
                pillFill.color = container
                it.drawRoundRect(RectF(left, y, left + w, y + h), h / 2f, h / 2f, pillFill)
                it.save(); it.translate(Px.PADDING + Px.PILL_PAD_X, y + Px.PILL_PAD_Y); l.draw(it); it.restore()
            }
            y += h
        }

        /** Hàng hai ô nhãn-trên-giá-trị, cột bằng nhau, cách [Px.COLUMN_GAP]; chiều cao hàng theo ô cao hơn. */
        fun cells(left: ShareCell, right: ShareCell) {
            val colW = ((Px.CONTENT - Px.COLUMN_GAP) / 2).toInt()
            val cells = listOf(left, right).map { layout(it.label, label, colW, false) to layout(it.value, cellValue, colW, false) }
            cells.forEachIndexed { i, (lab, value) ->
                val x = Px.PADDING + i * (colW + Px.COLUMN_GAP)
                drawLayout(lab, x, y)
                drawLayout(value, x, y + lab.height + Px.LABEL_GAP)
            }
            y += cells.maxOf { (lab, value) -> lab.height + Px.LABEL_GAP + value.height }
        }

        private fun drawLayout(l: StaticLayout, x: Float, top: Float) {
            canvas?.let { it.save(); it.translate(x, top); l.draw(it); it.restore() }
        }
    }
}
