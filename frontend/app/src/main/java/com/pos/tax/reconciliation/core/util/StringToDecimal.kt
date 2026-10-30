package com.pos.tax.reconciliation.core.util

import java.math.BigDecimal

/** Số lượng từ máy chủ là chuỗi thập phân ("1.000"). Lỗi định dạng thì coi là 0, không bao giờ dùng Double. */
fun String?.toDecimal(): BigDecimal = this?.trim()?.toBigDecimalOrNull() ?: BigDecimal.ZERO
