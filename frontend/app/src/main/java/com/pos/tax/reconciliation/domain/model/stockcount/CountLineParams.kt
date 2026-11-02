package com.pos.tax.reconciliation.domain.model.stockcount

import java.math.BigDecimal

/** Một dòng đếm. Sản phẩm theo dõi hạn dùng bắt buộc có [batchId]; sản phẩm thường thì không. */
data class CountLineParams(
    val productId: String,
    val batchId: String?,
    val actualQuantity: BigDecimal,
    /** ISO-8601 UTC; null = lúc gửi. */
    val countedAt: String? = null
)
