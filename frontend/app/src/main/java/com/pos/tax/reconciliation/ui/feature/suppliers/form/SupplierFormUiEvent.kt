package com.pos.tax.reconciliation.ui.feature.suppliers.form

sealed interface SupplierFormUiEvent {
    data object OnRetryLoad : SupplierFormUiEvent
    data class OnNameChanged(val value: String) : SupplierFormUiEvent
    data class OnPhoneChanged(val value: String) : SupplierFormUiEvent
    data class OnEmailChanged(val value: String) : SupplierFormUiEvent
    data class OnAddressChanged(val value: String) : SupplierFormUiEvent
    data class OnNoteChanged(val value: String) : SupplierFormUiEvent
    data class OnActiveChanged(val value: Boolean) : SupplierFormUiEvent
    data object OnSubmit : SupplierFormUiEvent
}
