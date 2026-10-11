package com.pos.tax.reconciliation.domain.model.product

data class InventoryBatch(
    val id: String,
    val batchCode: String,
    val expiryDate: String,
    val quantity: Double
)
