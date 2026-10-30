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
    /** Nợ phát sinh khi lập phiếu, đồng; không đổi sau khi trả nợ. */
    val debtAmount: Long,
    /** Còn nợ hiện tại, đồng (0 khi đã trả đủ, không nợ hoặc phiếu đã hủy). */
    val debtRemainAmount: Long,
    /** UNPAID, PARTIAL, PAID, CANCELLED; null khi phiếu không có nợ. */
    val debtStatus: String?,
    val accountId: String?,
    val supplierDebtId: String?,
    val status: ImportReceiptStatus,
    val note: String?,
    val createdAt: String?,
    val cancelledAt: String?,
    val cancelReason: String?
) {
    val isCancelled: Boolean get() = status == ImportReceiptStatus.CANCELLED
    val hasOutstandingDebt: Boolean get() = !isCancelled && debtRemainAmount > 0L
    val isDebtPartial: Boolean get() = debtStatus.equals("PARTIAL", ignoreCase = true)
}
