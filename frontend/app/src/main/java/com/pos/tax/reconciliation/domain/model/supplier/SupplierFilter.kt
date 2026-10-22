package com.pos.tax.reconciliation.domain.model.supplier

data class SupplierFilter(
    val query: String = "",
    /** null = tất cả; "ACTIVE" hoặc "INACTIVE". */
    val status: String? = null,
    /** true = chỉ nhà cung cấp còn nợ; null = không lọc theo nợ. */
    val hasDebt: Boolean? = null
)
