package com.pos.tax.reconciliation.domain.model.stockcount

/** COUNT: đếm định kỳ. OPENING_BALANCE: nhập tồn đầu kỳ (chỉ sản phẩm chưa có biến động kho). */
enum class AdjustmentType(val code: String) {
    COUNT("COUNT"),
    OPENING_BALANCE("OPENING_BALANCE");

    companion object {
        fun fromCode(code: String?): AdjustmentType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: COUNT
    }
}
