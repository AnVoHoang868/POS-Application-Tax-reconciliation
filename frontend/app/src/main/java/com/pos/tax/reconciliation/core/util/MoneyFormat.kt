package com.pos.tax.reconciliation.core.util

/** Dấu trừ thật (U+2212), khác dấu gạch nối. */
private const val MINUS = "−"

/** Số tiền có thể âm (tồn quỹ, VAT/TNCN quý âm): dấu "−" thật ở đầu, không thêm "+". */
fun formatBalance(amount: Long): String =
    if (amount < 0) MINUS + MoneyInput.format(Math.abs(amount)) else MoneyInput.format(amount)
