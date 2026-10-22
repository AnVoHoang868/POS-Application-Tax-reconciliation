package com.pos.tax.reconciliation.domain.model.supplier

data class SupplierReceiptBrief(
    val id: String,
    val receiptCode: String,
    val importTime: String?,
    val totalAmount: Long,
    val paidAmount: Long,
    val debtAmount: Long,
    /** COMPLETED hoặc CANCELLED. */
    val status: String
) {
    val isCancelled: Boolean get() = status.equals("CANCELLED", ignoreCase = true)
}
