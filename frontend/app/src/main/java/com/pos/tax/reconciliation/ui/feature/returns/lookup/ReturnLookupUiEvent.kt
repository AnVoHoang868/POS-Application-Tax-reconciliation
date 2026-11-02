package com.pos.tax.reconciliation.ui.feature.returns.lookup

sealed interface ReturnLookupUiEvent {
    data class OnQueryChanged(val value: String) : ReturnLookupUiEvent
    data object OnRetry : ReturnLookupUiEvent
}
