package com.pos.tax.reconciliation.ui.feature.account.components

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Currency formatting utility for Account and Cashbook screens.
 * Formats Long amounts to Vietnamese Dong (VND) with standard thousand separators.
 */
object CurrencyFormatter {
    private val symbols = DecimalFormatSymbols(Locale("vi", "VN")).apply {
        groupingSeparator = '.'
        decimalSeparator = ','
    }

    private val formatter = DecimalFormat("#,##0", symbols)

    fun formatVnd(amount: Long?): String {
        if (amount == null) return "0 đ"
        return com.pos.tax.reconciliation.core.util.MoneyInput.format(amount) // một bộ định dạng tiền duy nhất
    }

    fun formatMasked(amount: Long?, isHidden: Boolean): String {
        if (isHidden) return "•••••••• đ"
        return formatVnd(amount)
    }

    fun formatDiffVnd(diff: Long): String {
        val sign = when {
            diff > 0 -> "+"
            else -> ""
        }
        return "$sign${formatter.format(diff)} đ"
    }

    fun maskAccountNumber(accountNumber: String?): String {
        if (accountNumber.isNullOrBlank()) return ""
        val trimmed = accountNumber.trim()
        return if (trimmed.length > 4) {
            "•••• ${trimmed.takeLast(4)}"
        } else {
            trimmed
        }
    }

    /** Số tiền gọn cho thẻ nhỏ: 85.600.000 -> "85,6 tr"; dưới một triệu giữ nguyên số đầy đủ. */
    fun formatCompact(amount: Long): String {
        val abs = kotlin.math.abs(amount)
        return when {
            abs >= 1_000_000_000L -> "${trimZero(amount / 1_000_000_000.0)} tỷ"
            abs >= 1_000_000L -> "${trimZero(amount / 1_000_000.0)} tr"
            else -> formatVnd(amount)
        }
    }

    private fun trimZero(value: Double): String {
        val text = String.format(Locale("vi", "VN"), "%.1f", value)
        return text.removeSuffix(",0")
    }
}
