package com.pos.tax.reconciliation.ui.feature.suppliers.components

/** "2026-10-30" -> "30/10/2026"; rỗng nếu không đúng dạng ngày. */
internal fun formatSupplierDate(date: String?): String {
    val parts = date?.take(10)?.split("-").orEmpty()
    return if (parts.size == 3 && parts[0].length == 4) "${parts[2]}/${parts[1]}/${parts[0]}" else ""
}
