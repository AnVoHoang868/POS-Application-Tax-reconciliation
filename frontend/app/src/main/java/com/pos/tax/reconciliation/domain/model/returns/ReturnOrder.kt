package com.pos.tax.reconciliation.domain.model.returns

/** Phiếu trả hàng đầy đủ. Khi PENDING_APPROVAL, kho và quỹ chưa thay đổi. */
data class ReturnOrder(
    val summary: ReturnSummary,
    val accountName: String,
    val customerId: String?,
    val approvedBy: String?,
    val approvedAt: String?,
    val rejectedBy: String?,
    val rejectedAt: String?,
    val rejectReason: String?,
    val loyaltyPointsReversed: Int,
    val loyaltyPointsRestored: Int,
    val lines: List<ReturnLine>
) {
    val id: String get() = summary.id
    val status: ReturnStatus get() = summary.status
}
