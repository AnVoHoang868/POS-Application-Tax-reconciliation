package com.pos.tax.reconciliation.ui.feature.imports.form.picker

sealed interface QuickAddProductUiEvent {
    data object OnShown : QuickAddProductUiEvent
    data class OnNameChanged(val value: String) : QuickAddProductUiEvent
    data class OnPriceChanged(val value: String) : QuickAddProductUiEvent
    data class OnCategorySelected(val categoryId: String?) : QuickAddProductUiEvent
    data class OnTrackExpiryChanged(val value: Boolean) : QuickAddProductUiEvent
    data object OnSubmit : QuickAddProductUiEvent
}
