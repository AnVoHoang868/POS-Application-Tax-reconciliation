package com.pos.tax.reconciliation.domain.model.importreceipt

data class ImportReceipt(
    /** UUIDv7 do app sinh khi lập phiếu. */
    val id: String,
    val receiptCode: String,
    val supplier: ImportSupplierRef,
    val importTime: String?,
    val totalAmount: Long,
    /** Số tiền trả ngay, đồng. */
    val paidAmount: Long,
    /** Phần còn nợ nhà cung cấp, đồng. */
    val debtAmount: Long,
    val accountId: String?,
    val supplierDebtId: String?,
    val status: ImportReceiptStatus,
    val note: String?,
    val createdAt: String?,
    val cancelledAt: String?,
    val cancelReason: String?
) {
    val isCancelled: Boolean get() = status == ImportReceiptStatus.CANCELLED
}
