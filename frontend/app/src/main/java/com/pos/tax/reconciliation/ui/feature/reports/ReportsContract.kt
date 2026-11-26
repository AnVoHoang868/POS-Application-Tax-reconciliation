package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.domain.model.reports.InventoryPage
import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.domain.model.reports.TopProduct

/** The cards of the Reports tab; each opens its own sub screen. */
enum class ReportCard { Revenue, ProfitLoss, Cashflow, Products, Inventory }

data class ReportsUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val revenue: ReportSection<RevenueReport> = ReportSection(),
    /** Same length, just before the period: only used for the "compared with last period" line, its errors stay silent. */
    val previousRevenue: ReportSection<RevenueReport> = ReportSection(),
    val profitLoss: ReportSection<ProfitLoss> = ReportSection(),
    val cashflow: ReportSection<CashflowReport> = ReportSection(),
    val top: ReportSection<List<TopProduct>> = ReportSection(),
    val inventory: ReportSection<InventoryPage> = ReportSection()
) : PeriodReportState<ReportsUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)

    /** A card is reloading while its old figure stays on screen (a thin progress bar shows it). */
    val isReloading: Boolean
        get() = revenue.isReloading || profitLoss.isReloading || cashflow.isReloading || top.isReloading || inventory.isReloading

    /** Revenue change against the previous period in whole percent; null when there is nothing to compare with. */
    val revenueChangePercent: Int?
        get() {
            val current = revenue.data ?: return null
            val previous = previousRevenue.data ?: return null
            return ReportPeriodRules.percentChange(current.totalNetRevenue, previous.totalNetRevenue)
        }
}

sealed interface ReportsUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : ReportsUiEvent
    data class OnPeriod(val event: PeriodEvent) : ReportsUiEvent
    data object OnRefresh : ReportsUiEvent
    data class OnRetry(val card: ReportCard) : ReportsUiEvent
}
