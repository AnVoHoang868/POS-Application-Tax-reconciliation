package com.pos.tax.reconciliation.ui.feature.returns.lookup

sealed interface ReturnLookupUiEffect {
    data class ShowMessage(val message: String) : ReturnLookupUiEffect
}
