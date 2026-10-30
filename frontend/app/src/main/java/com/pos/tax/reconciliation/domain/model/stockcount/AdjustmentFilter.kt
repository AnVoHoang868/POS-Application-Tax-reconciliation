package com.pos.tax.reconciliation.domain.model.stockcount

data class AdjustmentFilter(
    val status: AdjustmentStatus? = null,
    val fromDate: String? = null,
    val toDate: String? = null
)
