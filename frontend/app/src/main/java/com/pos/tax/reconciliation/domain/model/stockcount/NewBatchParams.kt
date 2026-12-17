package com.pos.tax.reconciliation.domain.model.stockcount

/** Lô mới tạo cùng phiếu tồn đầu kỳ. [expiryDate] dạng yyyy-MM-dd. */
data class NewBatchParams(
    val batchCode: String,
    val expiryDate: String
)
