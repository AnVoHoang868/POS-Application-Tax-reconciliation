package com.pos.tax.reconciliation.ui.feature.products.combo

import com.pos.tax.reconciliation.domain.model.product.Product

data class ComboRow(
    val productId: String,
    val name: String,
    val sku: String,
    val quantityText: String,
    val quantityError: String? = null,
    val imageUrl: String? = null
)

data class ComboEditorUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val comboName: String = "",
    val rows: List<ComboRow> = emptyList(),
    val canWrite: Boolean = false,
    val isSaving: Boolean = false,
    val pickerOpen: Boolean = false,
    val pickerQuery: String = "",
    val pickerLoading: Boolean = false,
    val pickerResults: List<Product> = emptyList()
)

sealed interface ComboEditorUiEvent {
    data object OnRetryLoad : ComboEditorUiEvent
    data object OnOpenPicker : ComboEditorUiEvent
    data object OnClosePicker : ComboEditorUiEvent
    data class OnPickerQueryChanged(val value: String) : ComboEditorUiEvent
    data class OnPickProduct(val product: Product) : ComboEditorUiEvent
    data class OnQuantityChanged(val productId: String, val value: String) : ComboEditorUiEvent
    data class OnRemoveRow(val productId: String) : ComboEditorUiEvent
    data object OnSave : ComboEditorUiEvent
}

sealed interface ComboEditorUiEffect {
    data class ShowToast(val message: String) : ComboEditorUiEffect
    data object Saved : ComboEditorUiEffect
}
