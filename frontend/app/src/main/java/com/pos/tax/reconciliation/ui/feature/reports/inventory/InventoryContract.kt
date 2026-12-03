package com.pos.tax.reconciliation.ui.feature.reports.inventory

import com.pos.tax.reconciliation.domain.model.reports.InventoryFilter
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenState
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

/** Stock valuation, a snapshot of today: no period. The totals cover every product, the list is paged. */
data class InventoryUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    val filter: InventoryFilter = InventoryFilter.VALUE,
    val search: String = "",
    val inventory: ReportSection<InventoryPage> = ReportSection(),
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false
) : ReportScreenState<InventoryUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)

    val hasMore: Boolean get() = inventory.data?.nextCursor != null
}

sealed interface InventoryUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : InventoryUiEvent
    data class OnFilterChanged(val filter: InventoryFilter) : InventoryUiEvent
    data class OnSearchChanged(val query: String) : InventoryUiEvent
    data object OnRetry : InventoryUiEvent
    data object OnLoadMore : InventoryUiEvent
}
