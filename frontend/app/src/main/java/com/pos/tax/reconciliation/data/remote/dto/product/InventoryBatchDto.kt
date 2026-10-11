package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class InventoryBatchDto(
    @Json(name = "id") val id: String,
    @Json(name = "batch_code") val batchCode: String = "",
    @Json(name = "expiry_date") val expiryDate: String = "",
    @Json(name = "quantity") val quantity: Double = 0.0
) {
    fun toDomain() = InventoryBatch(id, batchCode, expiryDate, quantity)
}
