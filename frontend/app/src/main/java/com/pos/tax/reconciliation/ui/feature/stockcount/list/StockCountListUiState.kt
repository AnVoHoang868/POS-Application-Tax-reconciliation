package com.pos.tax.reconciliation.ui.feature.stockcount.list

import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentStatus
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary

data class StockCountListUiState(
    /** null = tất cả trạng thái. */
    val status: AdjustmentStatus? = null,
    val items: List<AdjustmentSummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null,
    /** Có quyền lập phiếu (stock.count). */
    val canCreate: Boolean = false,
    /** Có quyền duyệt (stock.adjust.approve): phiếu nháp được làm nổi bật là "chờ bạn duyệt". */
    val canApprove: Boolean = false
)
