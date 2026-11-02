package com.pos.tax.reconciliation.core.util

import java.math.BigDecimal
import java.math.RoundingMode

private const val QUANTITY_SCALE = 3

/** Chuỗi gửi lên máy chủ: đúng 3 chữ số thập phân ("8.000"). */
fun BigDecimal.toQuantityString(): String = setScale(QUANTITY_SCALE, RoundingMode.HALF_UP).toPlainString()

/** Chuỗi hiển thị: bỏ số 0 thừa ("8", "2.5"). */
fun BigDecimal.toDisplayString(): String =
    if (signum() == 0) "0" else stripTrailingZeros().toPlainString()
