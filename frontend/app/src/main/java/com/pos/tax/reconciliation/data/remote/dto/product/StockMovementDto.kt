package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.StockMovement
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class StockMovementDto(
    @Json(name = "id") val id: String,
    @Json(name = "movement_type") val movementType: String = "",
    @Json(name = "quantity") val quantity: Double = 0.0,
    @Json(name = "balance_after") val balanceAfter: Double = 0.0,
    @Json(name = "unit_cost") val unitCost: Long = 0,
    @Json(name = "occurred_at") val occurredAt: String = ""
) {
    fun toDomain() = StockMovement(id, movementType, quantity, balanceAfter, unitCost, occurredAt)
}
