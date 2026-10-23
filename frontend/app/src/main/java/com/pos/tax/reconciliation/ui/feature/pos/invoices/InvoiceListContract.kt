package com.pos.tax.reconciliation.ui.feature.pos.invoices

import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary

data class InvoiceListUiState(
    val query: String = "",
    /** null = tất cả trạng thái. */
    val status: InvoiceStatus? = null,
    val invoices: List<InvoiceSummary> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
) {
    val hasActiveFilter: Boolean get() = query.isNotBlank() || status != null
}

sealed interface InvoiceListUiEvent {
    data object OnScreenResumed : InvoiceListUiEvent
    data object OnRefresh : InvoiceListUiEvent
    data class OnQueryChanged(val value: String) : InvoiceListUiEvent
    data class OnStatusSelected(val status: InvoiceStatus?) : InvoiceListUiEvent
    data object OnLoadMore : InvoiceListUiEvent
}

sealed interface InvoiceListUiEffect {
    data class ShowMessage(val message: String) : InvoiceListUiEffect
}
