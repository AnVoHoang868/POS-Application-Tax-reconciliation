package com.pos.tax.reconciliation.ui.feature.stockcount.detail

import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import java.math.BigDecimal

data class StockCountDetailUiState(
    val adjustment: StockAdjustment? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    /** Đang gọi duyệt/hủy. */
    val isActing: Boolean = false,
    /** Có quyền duyệt (stock.adjust.approve): được xem tồn hệ thống và chênh lệch. */
    val canApprove: Boolean = false,
    val currentUserId: String? = null,
    val dialog: StockCountDetailDialog = StockCountDetailDialog.None
) {
    private val isDraft: Boolean get() = adjustment?.isDraft == true
    private val isCreator: Boolean
        get() = currentUserId != null && adjustment?.summary?.createdBy == currentUserId

    /** Duyệt: người có quyền duyệt, chỉ phiếu nháp. */
    val canApproveNow: Boolean get() = isDraft && canApprove

    /** Sửa và hủy: phiếu nháp, do chính người lập hoặc người có quyền duyệt. */
    val canEdit: Boolean get() = isDraft && (canApprove || isCreator)
    val canCancel: Boolean get() = canEdit

    val hasActions: Boolean get() = canApproveNow || canEdit || canCancel

    /** Đếm mù: chỉ người duyệt thấy tồn hệ thống và chênh lệch. */
    val showDiff: Boolean get() = canApprove

    private val diffs: List<BigDecimal> get() = adjustment?.lines.orEmpty().mapNotNull { it.diffQuantity }
    val hasDiffData: Boolean get() = diffs.isNotEmpty()
    val totalSurplus: BigDecimal
        get() = diffs.filter { it.signum() > 0 }.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
    val totalDeficit: BigDecimal
        get() = diffs.filter { it.signum() < 0 }.fold(BigDecimal.ZERO) { acc, v -> acc.add(v.abs()) }
}
