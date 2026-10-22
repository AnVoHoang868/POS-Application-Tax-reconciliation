package com.pos.tax.reconciliation.domain.model.importreceipt

/** Khoản nợ nhà cung cấp sinh ra từ phiếu nhập (tối đa một khoản mỗi phiếu). */
data class ImportReceiptDebt(
    val id: String,
    val totalAmount: Long,
    val paidAmount: Long,
    val remainAmount: Long,
    /** Ngày dạng yyyy-MM-dd; có thể không có. */
    val dueDate: String?,
    /** UNPAID, PARTIAL hoặc PAID. */
    val status: String
)
