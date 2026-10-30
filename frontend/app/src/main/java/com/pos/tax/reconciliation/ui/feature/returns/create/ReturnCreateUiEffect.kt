package com.pos.tax.reconciliation.ui.feature.returns.create

sealed interface ReturnCreateUiEffect {
    data class ShowMessage(val message: String) : ReturnCreateUiEffect
    data class Created(val returnId: String) : ReturnCreateUiEffect
}
