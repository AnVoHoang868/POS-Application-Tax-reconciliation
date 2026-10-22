package com.pos.tax.reconciliation.ui.feature.imports.list

sealed interface ImportListUiEvent {
    data object OnScreenResumed : ImportListUiEvent
    data object OnRefresh : ImportListUiEvent
    data class OnQueryChanged(val value: String) : ImportListUiEvent
    data class OnFilterSelected(val filter: ImportQuickFilter) : ImportListUiEvent
    data object OnLoadMore : ImportListUiEvent
}
