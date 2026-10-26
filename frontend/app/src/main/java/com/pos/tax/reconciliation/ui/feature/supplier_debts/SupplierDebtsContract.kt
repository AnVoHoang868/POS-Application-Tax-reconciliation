package com.pos.tax.reconciliation.ui.feature.supplier_debts

import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtFilter
import com.pos.tax.reconciliation.domain.model.supplierdebt.TopSupplierDebt

/** Bộ lọc nhanh trên sổ nợ; chọn một cái tại một thời điểm. */
enum class DebtQuickFilter(val status: DebtStatus?, val overdue: Boolean?) {
    ALL(null, null),
    OVERDUE(null, true),
    UNPAID(DebtStatus.UNPAID, null),
    PARTIAL(DebtStatus.PARTIAL, null),
    PAID(DebtStatus.PAID, null)
}

data class SupplierDebtsUiState(
    val summary: DebtSummary? = null,
    val debts: List<SupplierDebt> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    val quickFilter: DebtQuickFilter = DebtQuickFilter.ALL,
    /** Đang lọc theo một nhà cung cấp (chọn từ danh sách nợ nhiều nhất). */
    val supplierFilter: TopSupplierDebt? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
) {
    val hasActiveFilter: Boolean get() = quickFilter != DebtQuickFilter.ALL || supplierFilter != null

    fun toFilter() = SupplierDebtFilter(
        supplierId = supplierFilter?.supplierId,
        status = quickFilter.status,
        overdue = quickFilter.overdue
    )
}

sealed interface SupplierDebtsUiEvent {
    data object OnScreenResumed : SupplierDebtsUiEvent
    data object OnRefresh : SupplierDebtsUiEvent
    data class OnFilterSelected(val filter: DebtQuickFilter) : SupplierDebtsUiEvent
    data class OnSupplierSelected(val supplier: TopSupplierDebt) : SupplierDebtsUiEvent
    data object OnClearSupplier : SupplierDebtsUiEvent
    data object OnLoadMore : SupplierDebtsUiEvent
}

sealed interface SupplierDebtsUiEffect {
    data class ShowToast(val message: String) : SupplierDebtsUiEffect
}
