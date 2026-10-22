package com.pos.tax.reconciliation.ui.feature.imports.components

import java.math.BigDecimal

/** "2026-10-30" -> "30/10/2026"; rỗng nếu không đúng dạng ngày. */
internal fun formatImportDateOnly(date: String?): String {
    val parts = date?.take(10)?.split("-").orEmpty()
    return if (parts.size == 3 && parts[0].length == 4) "${parts[2]}/${parts[1]}/${parts[0]}" else ""
}

/** Số lượng gọn: 20.0 -> "20", 1.5 -> "1,5", tối đa 3 chữ số thập phân. */
internal fun formatImportQuantity(quantity: Double): String =
    BigDecimal.valueOf(quantity).stripTrailingZeros().toPlainString().replace('.', ',')
