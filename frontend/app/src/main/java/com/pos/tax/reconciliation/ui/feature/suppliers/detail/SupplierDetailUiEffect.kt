package com.pos.tax.reconciliation.ui.feature.suppliers.detail

sealed interface SupplierDetailUiEffect {
    data class ShowToast(val message: String) : SupplierDetailUiEffect
    data object Deleted : SupplierDetailUiEffect
}
