package com.pos.tax.reconciliation.ui.feature.suppliers.form

sealed interface SupplierFormUiEffect {
    data class ShowToast(val message: String) : SupplierFormUiEffect
    data class Saved(val supplierId: String) : SupplierFormUiEffect
}
