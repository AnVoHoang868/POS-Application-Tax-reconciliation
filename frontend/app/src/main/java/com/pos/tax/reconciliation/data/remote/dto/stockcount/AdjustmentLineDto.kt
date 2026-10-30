package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.pos.tax.reconciliation.core.util.toDecimal
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentLine
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AdjustmentLineDto(
    @Json(name = "id") val id: Long = 0L,
    @Json(name = "line_no") val lineNo: Int = 0,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "batch_id") val batchId: String? = null,
    @Json(name = "batch_code") val batchCode: String? = null,
    @Json(name = "counted_at") val countedAt: String? = null,
    @Json(name = "actual_quantity") val actualQuantity: String = "0",
    @Json(name = "system_quantity") val systemQuantity: String? = null,
    @Json(name = "diff_quantity") val diffQuantity: String? = null,
    @Json(name = "unit_cost") val unitCost: Long? = null
) {
    fun toDomain() = AdjustmentLine(
        id = id, lineNo = lineNo, productId = productId, productName = productName, sku = sku, batchId = batchId,
        batchCode = batchCode, countedAt = countedAt, actualQuantity = actualQuantity.toDecimal(),
        systemQuantity = systemQuantity?.toDecimal(), diffQuantity = diffQuantity?.toDecimal(), unitCost = unitCost
    )
}
