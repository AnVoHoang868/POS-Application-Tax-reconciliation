package com.pos.tax.reconciliation.domain.model.product

data class ProductFilter(
    val query: String = "",
    val categoryId: String? = null,
    val productType: ProductType? = null,
    val lowStock: Boolean = false,
    val nearExpiry: Boolean = false,
    val includeStopSelling: Boolean = true
)
