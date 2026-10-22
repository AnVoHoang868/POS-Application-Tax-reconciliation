package com.pos.tax.reconciliation.ui.feature.suppliers.list

sealed interface SupplierListUiEvent {
    data object OnScreenResumed : SupplierListUiEvent
    data object OnRefresh : SupplierListUiEvent
    data class OnQueryChanged(val value: String) : SupplierListUiEvent
    data class OnFilterSelected(val filter: SupplierQuickFilter) : SupplierListUiEvent
    data object OnLoadMore : SupplierListUiEvent
}
