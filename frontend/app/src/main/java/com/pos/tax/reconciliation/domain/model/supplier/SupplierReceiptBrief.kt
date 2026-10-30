package com.pos.tax.reconciliation.domain.model.supplier

data class SupplierReceiptBrief(
    val id: String,
    val receiptCode: String,
    val importTime: String?,
    val totalAmount: Long,
    val paidAmount: Long,
    /** Nợ phát sinh khi lập phiếu. */
    val debtAmount: Long,
    /** Còn nợ hiện tại (0 khi đã trả đủ, không nợ hoặc phiếu đã hủy). */
    val debtRemainAmount: Long,
    /** COMPLETED hoặc CANCELLED. */
    val status: String
) {
    val isCancelled: Boolean get() = status.equals("CANCELLED", ignoreCase = true)
    val hasOutstandingDebt: Boolean get() = !isCancelled && debtRemainAmount > 0L
}
