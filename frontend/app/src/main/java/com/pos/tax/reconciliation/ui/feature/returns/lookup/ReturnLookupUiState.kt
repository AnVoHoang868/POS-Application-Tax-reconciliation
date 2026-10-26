package com.pos.tax.reconciliation.ui.feature.returns.lookup

import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice

data class ReturnLookupUiState(
    val query: String = "",
    val invoices: List<ReturnableInvoice> = emptyList(),
    /** true sau khi đã tra ít nhất một lần với từ khóa không rỗng. */
    val hasSearched: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null
)
