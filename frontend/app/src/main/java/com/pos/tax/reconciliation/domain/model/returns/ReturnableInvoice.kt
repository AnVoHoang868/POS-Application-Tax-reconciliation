package com.pos.tax.reconciliation.domain.model.returns

/** Hóa đơn đủ điều kiện trả hàng cùng các dòng còn trả được. */
data class ReturnableInvoice(
    val invoiceId: String,
    val invoiceCode: String,
    val returnState: InvoiceReturnState,
    val customerId: String?,
    val customerName: String?,
    val paymentAmount: Long,
    val completedAt: String?,
    /** Hóa đơn có voucher: phải trả hết toàn bộ hàng trong một lần. */
    val fullReturnRequired: Boolean,
    /** Còn phiếu trả đang chờ duyệt: chưa lập thêm phiếu mới. */
    val hasPendingReturn: Boolean,
    val lines: List<ReturnableLine>
)
