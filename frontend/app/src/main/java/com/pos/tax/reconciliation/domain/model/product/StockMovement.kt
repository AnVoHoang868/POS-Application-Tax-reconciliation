package com.pos.tax.reconciliation.domain.model.product

data class StockMovement(
    val id: String,
    val movementType: String,
    val quantity: Double,
    val balanceAfter: Double,
    val unitCost: Long,
    val occurredAt: String
)
