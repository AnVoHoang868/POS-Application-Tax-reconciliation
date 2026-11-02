package com.pos.tax.reconciliation.ui.feature.returns.detail

import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus

data class ReturnDetailUiState(
    val order: ReturnOrder? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val canApprove: Boolean = false,
    val showApproveDialog: Boolean = false,
    val showRejectDialog: Boolean = false,
    val rejectReason: String = "",
    val isActing: Boolean = false
) {
    /** Chỉ phiếu chờ duyệt và người có quyền duyệt mới thấy nút Duyệt/Từ chối. */
    val canAct: Boolean get() = canApprove && order?.status == ReturnStatus.PENDING_APPROVAL
}
