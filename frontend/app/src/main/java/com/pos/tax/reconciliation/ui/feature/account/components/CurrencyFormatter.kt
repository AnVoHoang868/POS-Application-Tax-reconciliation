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
        return "${formatter.format(amount)} đ"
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
}
