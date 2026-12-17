package com.pos.tax.reconciliation.ui.feature.stockcount

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.domain.model.stockcount.StockCountErrorCode

/** Thông báo tiếng Việt cụ thể cho mã lỗi riêng của kiểm kê; null nếu không phải mã riêng (dùng message máy chủ). */
@StringRes
internal fun AppError.stockCountMessageRes(): Int? = when (apiCode) {
    StockCountErrorCode.NOT_DRAFT -> R.string.stockcount_error_not_draft
    StockCountErrorCode.PRODUCT_NOT_TRACKED -> R.string.stockcount_error_not_tracked
    StockCountErrorCode.OPENING_BALANCE_NOT_ALLOWED -> R.string.stockcount_error_opening_not_allowed
    StockCountErrorCode.BATCH_EXISTS -> R.string.stockcount_error_batch_exists
    else -> null
}
