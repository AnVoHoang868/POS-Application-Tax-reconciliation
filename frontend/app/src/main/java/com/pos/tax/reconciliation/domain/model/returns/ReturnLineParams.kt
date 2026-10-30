package com.pos.tax.reconciliation.domain.model.returns

import java.math.BigDecimal

/** Một dòng yêu cầu trả. Hàng có serial: bắt buộc nêu đúng serial. */
data class ReturnLineParams(
    val invoiceDetailId: String,
    val quantity: BigDecimal,
    val serial: String?,
    val restock: Boolean,
    val reason: String?
)
