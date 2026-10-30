package com.pos.tax.reconciliation.ui.feature.stockcount.form

import com.pos.tax.reconciliation.R
import java.math.BigDecimal

/** Quy tắc số đếm: không âm, tối đa 3 chữ số thập phân, không quá 999.999.999,999. Số 0 hợp lệ (đếm không còn hàng). */
object CountQuantityRules {
    const val MAX_INPUT_LENGTH = 14
    private const val MAX_DECIMALS = 3
    private val MAX_VALUE = BigDecimal("999999999.999")

    /** Chỉ giữ chữ số và một dấu thập phân; dấu phẩy được đổi thành dấu chấm. */
    fun sanitize(raw: String): String {
        val builder = StringBuilder()
        var seenDot = false
        for (ch in raw.replace(',', '.')) {
            when {
                ch in '0'..'9' -> builder.append(ch)
                ch == '.' && !seenDot -> {
                    seenDot = true
                    builder.append(ch)
                }
            }
        }
        return builder.toString()
    }

    fun parse(text: String): CountQuantityResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return CountQuantityResult.Invalid(R.string.stockcount_error_qty_required)
        val value = trimmed.toBigDecimalOrNull()
            ?: return CountQuantityResult.Invalid(R.string.stockcount_error_qty_invalid)
        if (value.stripTrailingZeros().scale() > MAX_DECIMALS) {
            return CountQuantityResult.Invalid(R.string.stockcount_error_qty_decimals)
        }
        if (value > MAX_VALUE) return CountQuantityResult.Invalid(R.string.stockcount_error_qty_too_large)
        return CountQuantityResult.Valid(value)
    }
}
