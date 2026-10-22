package com.pos.tax.reconciliation.ui.feature.suppliers.detail

sealed interface SupplierDetailUiEvent {
    data object OnScreenResumed : SupplierDetailUiEvent
    data object OnRetry : SupplierDetailUiEvent
    data object OnDeleteClick : SupplierDetailUiEvent
    data object OnConfirmDelete : SupplierDetailUiEvent
    data object OnDismissDialog : SupplierDetailUiEvent
}
