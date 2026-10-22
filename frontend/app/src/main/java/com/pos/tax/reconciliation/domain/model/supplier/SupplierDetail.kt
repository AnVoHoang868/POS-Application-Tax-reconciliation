package com.pos.tax.reconciliation.domain.model.supplier

data class SupplierDetail(
    val supplier: Supplier,
    /** Tối đa 10 phiếu nhập gần nhất. */
    val recentReceipts: List<SupplierReceiptBrief>,
    /** Các khoản nợ chưa trả hết (UNPAID, PARTIAL). */
    val openDebts: List<SupplierDebtBrief>
)
