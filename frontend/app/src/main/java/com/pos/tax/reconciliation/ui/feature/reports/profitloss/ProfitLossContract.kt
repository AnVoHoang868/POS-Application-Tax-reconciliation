package com.pos.tax.reconciliation.ui.feature.reports.profitloss

import com.pos.tax.reconciliation.domain.model.reports.ProfitLoss
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodReportState
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection

data class ProfitLossUiState(
    override val access: ReportAccess = ReportAccess(),
    override val isOnline: Boolean = true,
    override val period: PeriodState,
    val profitLoss: ReportSection<ProfitLoss> = ReportSection(),
    /** The period of the same length just before; stays null if it cannot be loaded (the comparison is then left out). */
    val previous: ProfitLoss? = null
) : PeriodReportState<ProfitLossUiState> {
    override fun withAccess(access: ReportAccess) = copy(access = access)
    override fun withOnline(online: Boolean) = copy(isOnline = online)
    override fun withPeriod(period: PeriodState) = copy(period = period)
}

sealed interface ProfitLossUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : ProfitLossUiEvent
    data class OnPeriod(val event: PeriodEvent) : ProfitLossUiEvent
    data object OnRetry : ProfitLossUiEvent
}
