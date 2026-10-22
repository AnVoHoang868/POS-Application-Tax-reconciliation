package com.pos.tax.reconciliation.ui.feature.suppliers.list

sealed interface SupplierListUiEffect {
    data class ShowToast(val message: String) : SupplierListUiEffect
}
