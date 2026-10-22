package com.pos.tax.reconciliation.ui.feature.imports.list

sealed interface ImportListUiEffect {
    data class ShowToast(val message: String) : ImportListUiEffect
}
