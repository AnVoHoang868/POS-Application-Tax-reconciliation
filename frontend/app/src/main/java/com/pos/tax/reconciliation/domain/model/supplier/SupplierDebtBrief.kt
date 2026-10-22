package com.pos.tax.reconciliation.domain.model.supplier

data class SupplierDebtBrief(
    val id: String,
    val importReceiptId: String,
    val totalAmount: Long,
    val paidAmount: Long,
    val remainAmount: Long,
    /** Ngày dạng yyyy-MM-dd; có thể không có. */
    val dueDate: String?,
    /** UNPAID, PARTIAL hoặc PAID. */
    val status: String,
    val createdAt: String?
)
