package com.pos.tax.reconciliation.domain.model.product

data class ProductPage(
    val items: List<Product>,
    val nextCursor: String?,
    val total: Long?
)
