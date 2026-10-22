package com.pos.tax.reconciliation.ui.feature.suppliers.list

import com.pos.tax.reconciliation.domain.model.supplier.Supplier

data class SupplierListUiState(
    /** import.create: được thêm nhà cung cấp. */
    val canCreate: Boolean = false,
    val query: String = "",
    val quickFilter: SupplierQuickFilter = SupplierQuickFilter.ALL,
    val suppliers: List<Supplier> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
) {
    val hasActiveFilter: Boolean get() = query.isNotBlank() || quickFilter != SupplierQuickFilter.ALL
}
