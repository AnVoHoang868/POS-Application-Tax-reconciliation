package com.pos.tax.reconciliation.ui.feature.imports.form

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MONEY_MAX_DIGITS
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_QUANTITY_MAX_DECIMALS
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_QUANTITY_MAX_INT_DIGITS
import java.math.BigDecimal

/** Luật nhập liệu cho một dòng hàng (thuần Kotlin, kiểm thử được). */
internal object ImportLineRules {
    private val MAX_QUANTITY = BigDecimal("1000000000")

    data class Errors(
        @StringRes val quantity: Int? = null,
        @StringRes val price: Int? = null,
        @StringRes val batch: Int? = null,
        @StringRes val expiry: Int? = null
    ) {
        val hasError: Boolean get() = quantity != null || price != null || batch != null || expiry != null
    }

    /** Chỉ giữ chữ số, không số 0 đứng đầu (giữ lại một số "0" nếu chỉ toàn số 0), tối đa 12 chữ số. */
    fun sanitizeMoney(text: String): String {
        val digits = text.filter { it.isDigit() }
        val trimmed = digits.trimStart('0')
        return (if (trimmed.isEmpty() && digits.isNotEmpty()) "0" else trimmed).take(IMPORT_MONEY_MAX_DIGITS)
    }

    /** Số lượng: chữ số và tối đa một dấu thập phân (chấp nhận ',' hoặc '.'), tối đa 3 số lẻ; luôn trả dấu '.'. */
    fun sanitizeQuantity(text: String): String {
        val normalized = text.replace(',', '.')
        val firstDot = normalized.indexOf('.')
        val intPart = (if (firstDot >= 0) normalized.substring(0, firstDot) else normalized)
            .filter { it.isDigit() }.take(IMPORT_QUANTITY_MAX_INT_DIGITS)
        if (firstDot < 0) return intPart
        val decimals = normalized.substring(firstDot + 1).filter { it.isDigit() }.take(IMPORT_QUANTITY_MAX_DECIMALS)
        return "${intPart.ifEmpty { "0" }}.$decimals"
    }

    fun parseQuantity(text: String): Double? =
        sanitizeQuantity(text).trimEnd('.').toBigDecimalOrNull()?.takeIf { it.signum() > 0 }?.toDouble()

    fun parsePrice(text: String): Long? = sanitizeMoney(text).toLongOrNull()

    fun validate(
        quantityText: String,
        priceText: String,
        trackExpiry: Boolean,
        batchCode: String,
        expiryPickerMillis: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): Errors {
        val qty = sanitizeQuantity(quantityText).trimEnd('.').toBigDecimalOrNull()
        return Errors(
            quantity = when {
                qty == null || qty.signum() <= 0 -> R.string.m3i_err_qty_required
                qty > MAX_QUANTITY -> R.string.m3i_err_qty_max
                else -> null
            },
            price = if (parsePrice(priceText) == null) R.string.m3i_err_price_required else null,
            batch = if (trackExpiry && batchCode.isBlank()) R.string.m3i_err_batch_required else null,
            expiry = when {
                !trackExpiry -> null
                expiryPickerMillis == null -> R.string.m3i_err_expiry_required
                ImportDates.isBeforeToday(expiryPickerMillis, nowMillis) -> R.string.m3i_err_expiry_past
                else -> null
            }
        )
    }

    /**
     * Dòng khác trong phiếu dùng cùng sản phẩm và số lô nhưng khác hạn dùng (máy chủ từ chối cặp này).
     * Số lô so sánh sau khi cắt khoảng trắng đầu cuối; hạn dùng là yyyy-MM-dd.
     */
    fun batchConflict(
        others: List<ImportFormLine>,
        productId: String,
        batchCode: String?,
        expiryIso: String?
    ): ImportFormLine? {
        val code = batchCode?.trim().orEmpty()
        if (code.isEmpty() || expiryIso == null) return null
        return others.firstOrNull {
            it.productId == productId && it.batchCode?.trim() == code && it.expiryDate != null && it.expiryDate != expiryIso
        }
    }

    /** Giá nhập so với giá bán: lớn hơn hoặc bằng giá bán nghĩa là bán ra hòa vốn hoặc lỗ. */
    fun isPriceNotBelowSelling(price: Long?, sellingPrice: Long?): Boolean =
        price != null && price > 0 && sellingPrice != null && sellingPrice > 0 && price >= sellingPrice
}
