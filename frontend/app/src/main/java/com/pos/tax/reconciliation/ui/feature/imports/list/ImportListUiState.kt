package com.pos.tax.reconciliation.ui.feature.imports.list

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt

data class ImportListUiState(
    /** import.create: được lập phiếu nhập mới. */
    val canCreate: Boolean = false,
    val query: String = "",
    val quickFilter: ImportQuickFilter = ImportQuickFilter.ALL,
    val receipts: List<ImportReceipt> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
) {
    val hasActiveFilter: Boolean get() = query.isNotBlank() || quickFilter != ImportQuickFilter.ALL
}
