package com.pos.tax.reconciliation.domain.model.product

data class StockMovementPage(
    val items: List<StockMovement>,
    val nextCursor: String?
)
