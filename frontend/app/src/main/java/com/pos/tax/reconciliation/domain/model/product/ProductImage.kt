package com.pos.tax.reconciliation.domain.model.product

data class ProductImage(
    val id: String,
    /** Địa chỉ đầy đủ (đã ghép với địa chỉ máy chủ). */
    val url: String,
    val isPrimary: Boolean
)
