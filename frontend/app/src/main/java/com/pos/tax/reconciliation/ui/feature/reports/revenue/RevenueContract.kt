package com.pos.tax.reconciliation.ui.feature.reports.revenue

import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.model.reports.RevenueReport
import com.pos.tax.reconciliation.ui.feature.reports.InvoiceListState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodReportState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

data class RevenueUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val groupByOverride: RevenueGroupBy? = null,
    val payment: PaymentFilter = PaymentFilter.ALL,
    val query: String = "",
    val showFilterSheet: Boolean = false,
    val revenue: ReportSection<RevenueReport> = ReportSection(),
    val invoices: InvoiceListState = InvoiceListState()
) : PeriodReportState<RevenueUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)

    /** Bucket size actually requested: the user's pick, else the default for the range length. */
    val groupBy: RevenueGroupBy get() = groupByOverride ?: ReportPeriodRules.defaultGroupBy(period.range)

    val filterActive: Boolean get() = payment != PaymentFilter.ALL
}

sealed interface RevenueUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : RevenueUiEvent
    data class OnPeriod(val event: PeriodEvent) : RevenueUiEvent
    data class OnGroupBySelected(val groupBy: RevenueGroupBy) : RevenueUiEvent
    data class OnPaymentSelected(val payment: PaymentFilter) : RevenueUiEvent
    data object OnOpenFilter : RevenueUiEvent
    data object OnCloseFilter : RevenueUiEvent
    data class OnQueryChanged(val query: String) : RevenueUiEvent
    data object OnRetryRevenue : RevenueUiEvent
    data object OnRetryInvoices : RevenueUiEvent
    data object OnLoadMoreInvoices : RevenueUiEvent
}
