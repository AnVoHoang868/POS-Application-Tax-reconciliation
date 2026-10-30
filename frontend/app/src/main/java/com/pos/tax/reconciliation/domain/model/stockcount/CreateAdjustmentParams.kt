package com.pos.tax.reconciliation.domain.model.stockcount

/** `id` là UUIDv7 sinh một lần khi mở màn hình, giữ nguyên khi thử lại. */
data class CreateAdjustmentParams(
    val id: String,
    val type: AdjustmentType,
    val reason: String?,
    val lines: List<CountLineParams>
)
