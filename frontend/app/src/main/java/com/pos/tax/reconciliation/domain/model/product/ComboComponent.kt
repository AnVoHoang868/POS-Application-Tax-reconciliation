package com.pos.tax.reconciliation.domain.model.product

data class ComboComponent(
    val productId: String,
    val sku: String,
    val name: String,
    val productType: ProductType,
    val quantity: Double,
    val imageUrl: String? = null
)
