package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.annotation.StringRes
import java.math.BigDecimal

/** Kết quả kiểm tra ô số đếm: hợp lệ kèm giá trị, hoặc lỗi kèm mã chuỗi (ViewModel không giữ chữ). */
sealed interface CountQuantityResult {
    data class Valid(val value: BigDecimal) : CountQuantityResult
    data class Invalid(@StringRes val messageRes: Int) : CountQuantityResult
}
