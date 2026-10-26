package com.pos.tax.reconciliation.ui.feature.returns.list

import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary

data class ReturnListUiState(
    /** null = tất cả trạng thái. */
    val status: ReturnStatus? = null,
    val returns: List<ReturnSummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null,
    /** Người có quyền duyệt: chip "Chờ duyệt" được nhấn mạnh. */
    val canApprove: Boolean = false
)
