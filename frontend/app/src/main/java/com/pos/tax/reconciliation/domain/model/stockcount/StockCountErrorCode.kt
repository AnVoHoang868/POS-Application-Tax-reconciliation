package com.pos.tax.reconciliation.domain.model.stockcount

/** Mã lỗi riêng của M8 kiểm kê. */
object StockCountErrorCode {
    const val NOT_DRAFT = "ADJUSTMENT_NOT_DRAFT"
    const val PRODUCT_NOT_TRACKED = "ADJUSTMENT_PRODUCT_NOT_TRACKED"
    const val OPENING_BALANCE_NOT_ALLOWED = "ADJUSTMENT_OPENING_BALANCE_NOT_ALLOWED"
    const val BATCH_EXISTS = "ADJUSTMENT_BATCH_EXISTS"
}
