package com.pos.tax.reconciliation.ui.feature.returns.list

sealed interface ReturnListUiEffect {
    data class ShowMessage(val message: String) : ReturnListUiEffect
}
