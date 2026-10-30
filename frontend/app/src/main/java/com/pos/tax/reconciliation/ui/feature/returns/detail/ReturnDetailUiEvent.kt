package com.pos.tax.reconciliation.ui.feature.returns.detail

sealed interface ReturnDetailUiEvent {
    data object OnRetry : ReturnDetailUiEvent
    data object OnApproveClick : ReturnDetailUiEvent
    data object OnApproveConfirm : ReturnDetailUiEvent
    data object OnRejectClick : ReturnDetailUiEvent
    data class OnRejectReasonChanged(val value: String) : ReturnDetailUiEvent
    data object OnRejectConfirm : ReturnDetailUiEvent
    data object OnDismissDialog : ReturnDetailUiEvent
}
