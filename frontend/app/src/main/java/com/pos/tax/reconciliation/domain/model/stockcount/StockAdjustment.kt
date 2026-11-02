package com.pos.tax.reconciliation.domain.model.stockcount

/** Phiếu kiểm kê đầy đủ. Chênh lệch tính tại thời điểm đếm, duyệt chỉ ghi bút toán chênh lệch (D13). */
data class StockAdjustment(
    val summary: AdjustmentSummary,
    val approvedBy: String?,
    val cancelledBy: String?,
    val cancelledAt: String?,
    val cancelReason: String?,
    val lines: List<AdjustmentLine>
) {
    val id: String get() = summary.id
    val status: AdjustmentStatus get() = summary.status
    val isDraft: Boolean get() = summary.status == AdjustmentStatus.DRAFT
}
