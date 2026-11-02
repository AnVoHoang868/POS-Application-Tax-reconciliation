package com.pos.tax.reconciliation.domain.model.stockcount

data class AdjustmentSummary(
    val id: String,
    val adjustmentCode: String,
    val adjustmentType: AdjustmentType,
    val status: AdjustmentStatus,
    val reason: String?,
    val createdBy: String,
    val createdByName: String?,
    val adjustmentTime: String?,
    val approvedAt: String?,
    val lineCount: Int
)
