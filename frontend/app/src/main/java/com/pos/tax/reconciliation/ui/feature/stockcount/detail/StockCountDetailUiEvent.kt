package com.pos.tax.reconciliation.ui.feature.stockcount.detail

sealed interface StockCountDetailUiEvent {
    /** Quay lại từ form sửa thì tải lại để thấy dữ liệu mới. */
    data object OnScreenResumed : StockCountDetailUiEvent
    data object OnRefresh : StockCountDetailUiEvent
    data object OnApproveClick : StockCountDetailUiEvent
    data object OnConfirmApprove : StockCountDetailUiEvent
    data object OnCancelClick : StockCountDetailUiEvent
    data class OnConfirmCancel(val reason: String) : StockCountDetailUiEvent
    data object OnDialogDismiss : StockCountDetailUiEvent
}
