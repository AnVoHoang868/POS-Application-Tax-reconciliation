package com.pos.tax.reconciliation.ui.feature.imports.detail

sealed interface ImportDetailUiEvent {
    data object OnScreenResumed : ImportDetailUiEvent
    data object OnRetry : ImportDetailUiEvent
    data object OnCancelClick : ImportDetailUiEvent
    data class OnReasonChanged(val value: String) : ImportDetailUiEvent
    data object OnConfirmCancel : ImportDetailUiEvent
    data object OnDismissCancel : ImportDetailUiEvent
    data object OnDismissBlocked : ImportDetailUiEvent
}
