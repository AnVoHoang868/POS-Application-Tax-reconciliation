package com.pos.tax.reconciliation.domain.model.returns

/** Mã lỗi riêng của M8 trả hàng; logic dựa vào mã, không so chuỗi thông báo. */
object ReturnErrorCode {
    const val INVOICE_NOT_COMPLETED = "RETURN_INVOICE_NOT_COMPLETED"
    const val QUANTITY_EXCEEDED = "RETURN_QUANTITY_EXCEEDED"
    const val SERIAL_MISMATCH = "RETURN_SERIAL_MISMATCH"
    const val COMBO_PARTIAL_NOT_SUPPORTED = "RETURN_COMBO_PARTIAL_NOT_SUPPORTED"
    const val PENDING_APPROVAL = "RETURN_PENDING_APPROVAL"
    const val SELF_APPROVAL = "RETURN_SELF_APPROVAL"
    /** Hóa đơn có voucher: bắt buộc trả hết trong một phiếu. */
    const val FULL_REQUIRED = "RETURN_FULL_REQUIRED"
    const val ACCOUNT_BALANCE_INSUFFICIENT = "ACCOUNT_BALANCE_INSUFFICIENT"
}
