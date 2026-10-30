package com.pos.tax.reconciliation.ui.feature.returns.create

import com.pos.tax.reconciliation.domain.model.returns.RefundMethod

sealed interface ReturnCreateUiEvent {
    data object OnRetry : ReturnCreateUiEvent
    data class OnToggleLine(val invoiceDetailId: String) : ReturnCreateUiEvent
    data class OnQuantityChanged(val invoiceDetailId: String, val value: String) : ReturnCreateUiEvent
    data class OnRestockChanged(val invoiceDetailId: String, val restock: Boolean) : ReturnCreateUiEvent
    data class OnLineReasonChanged(val invoiceDetailId: String, val value: String) : ReturnCreateUiEvent
    data class OnMethodSelected(val method: RefundMethod) : ReturnCreateUiEvent
    data class OnAccountSelected(val accountId: String) : ReturnCreateUiEvent
    data class OnReasonChanged(val value: String) : ReturnCreateUiEvent
    data object OnSubmit : ReturnCreateUiEvent
}
