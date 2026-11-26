package com.pos.tax.reconciliation.ui.feature.reports.products

import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.TopProduct
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodReportState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

data class ProductsUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val rank: ProductRank = ProductRank.QUANTITY,
    val top: ReportSection<List<TopProduct>> = ReportSection()
) : PeriodReportState<ProductsUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)

    /** The rankings on offer: profit only for `product.write`. */
    val ranks: List<ProductRank> get() = ProductRank.entries.filter { it != ProductRank.PROFIT || access.canSeeProfit }
}

sealed interface ProductsUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : ProductsUiEvent
    data class OnPeriod(val event: PeriodEvent) : ProductsUiEvent
    data class OnRankSelected(val rank: ProductRank) : ProductsUiEvent
    data object OnRetry : ProductsUiEvent
}
