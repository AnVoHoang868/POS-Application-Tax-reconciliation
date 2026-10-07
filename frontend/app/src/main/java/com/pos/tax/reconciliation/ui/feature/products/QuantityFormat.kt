package com.pos.tax.reconciliation.ui.feature.products

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Định dạng số lượng thập phân: bỏ phần thập phân thừa (3,000 → 3; 2,5 → 2,5). */
fun formatQuantity(value: Double): String {
    val symbols = DecimalFormatSymbols(Locale("vi", "VN"))
    return DecimalFormat("#,##0.###", symbols).format(value)
}

/** Chuyển chữ người dùng nhập thành số thập phân (chấp nhận dấu , hoặc .). Null nếu không hợp lệ. */
fun parseQuantity(text: String): Double? {
    val clean = text.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    return clean.toBigDecimalOrNull()?.takeIf { it >= BigDecimal.ZERO }?.toDouble()
}
