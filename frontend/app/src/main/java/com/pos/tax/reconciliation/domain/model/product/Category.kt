package com.pos.tax.reconciliation.domain.model.product

data class Category(
    val id: String,
    val name: String,
    val description: String?,
    val isActive: Boolean
)
