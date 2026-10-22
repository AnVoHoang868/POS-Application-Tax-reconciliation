package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.domain.model.supplier.Supplier

data class SupplierPickerUiState(
    val query: String = "",
    val suppliers: List<Supplier> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
)
