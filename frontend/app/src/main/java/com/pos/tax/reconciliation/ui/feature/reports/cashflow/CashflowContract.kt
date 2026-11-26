package com.pos.tax.reconciliation.ui.feature.reports.cashflow

import com.pos.tax.reconciliation.domain.model.reports.CashflowReport
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodReportState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

data class CashflowUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val cashflow: ReportSection<CashflowReport> = ReportSection()
) : PeriodReportState<CashflowUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)
}

sealed interface CashflowUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : CashflowUiEvent
    data class OnPeriod(val event: PeriodEvent) : CashflowUiEvent
    data object OnRetry : CashflowUiEvent
}
