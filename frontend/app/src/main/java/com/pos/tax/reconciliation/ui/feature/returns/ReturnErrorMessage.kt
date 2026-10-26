package com.pos.tax.reconciliation.ui.feature.returns

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.domain.model.returns.ReturnErrorCode

/** Thông báo tiếng Việt cho mã lỗi riêng của M8; null nếu không phải mã riêng (dùng message của máy chủ). */
@StringRes
internal fun AppError.returnErrorRes(): Int? = when (apiCode) {
    ReturnErrorCode.INVOICE_NOT_COMPLETED -> R.string.returns_err_invoice_not_completed
    ReturnErrorCode.QUANTITY_EXCEEDED -> R.string.returns_err_quantity_exceeded
    ReturnErrorCode.SERIAL_MISMATCH -> R.string.returns_err_serial_mismatch
    ReturnErrorCode.COMBO_PARTIAL_NOT_SUPPORTED -> R.string.returns_err_combo_partial
    ReturnErrorCode.PENDING_APPROVAL -> R.string.returns_err_pending_approval
    ReturnErrorCode.SELF_APPROVAL -> R.string.returns_err_self_approval
    ReturnErrorCode.FULL_REQUIRED -> R.string.returns_err_full_required
    ReturnErrorCode.ACCOUNT_BALANCE_INSUFFICIENT -> R.string.returns_err_balance_insufficient
    else -> null
}
