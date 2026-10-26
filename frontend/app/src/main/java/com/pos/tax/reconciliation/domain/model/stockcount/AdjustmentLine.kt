package com.pos.tax.reconciliation.domain.model.stockcount

import java.math.BigDecimal

/**
 * Dòng kiểm kê. [systemQuantity], [diffQuantity] và [unitCost] là null khi người xem không có quyền duyệt
 * (đếm mù: người đếm không xem tồn hệ thống).
 */
data class AdjustmentLine(
    val id: Long,
    val lineNo: Int,
    val productId: String,
    val productName: String,
    val sku: String,
    val batchId: String?,
    val batchCode: String?,
    val countedAt: String?,
    val actualQuantity: BigDecimal,
    val systemQuantity: BigDecimal?,
    val diffQuantity: BigDecimal?,
    val unitCost: Long?
)
