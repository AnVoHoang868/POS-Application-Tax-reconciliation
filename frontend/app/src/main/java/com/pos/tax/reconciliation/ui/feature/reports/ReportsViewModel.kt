package com.pos.tax.reconciliation.ui.feature.reports

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.PaymentFilter
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.domain.model.reports.RevenueGroupBy
import com.pos.tax.reconciliation.domain.usecase.reports.GetCashflowReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetInventoryValuationUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * Reports tab: one figure per card. All cards load in parallel as soon as `report.view` is known, each with its own
 * loading, error and empty state. The period lives here (and in [SavedStateHandle]); changing it reloads the period
 * cards, while the stock card is a snapshot of today and is left alone. Tapping a card is handled by the screen.
 */
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val clock: AppClock,
    permissionChecker: PermissionChecker,
    private val getRevenue: GetRevenueReportUseCase,
    private val getProfitLoss: GetProfitLossUseCase,
    private val getCashflow: GetCashflowReportUseCase,
    private val getTopProducts: GetTopProductsUseCase,
    private val getInventory: GetInventoryValuationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReportsUiState(period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis())))
    )
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) {
        _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::loadAll, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: ReportsUiEvent) {
        when (event) {
            is ReportsUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is ReportsUiEvent.OnPeriod -> onPeriod(event.event)
            ReportsUiEvent.OnRefresh -> {
                _uiState.update { it.copy(period = it.period.copy(today = VnDate.fromMillis(clock.nowMillis()))) }
                loadAll()
            }
            is ReportsUiEvent.OnRetry -> reload(event.card)
        }
    }

    private fun retryFailed() {
        val s = _uiState.value
        if (s.revenue.error != null) reload(ReportCard.Revenue)
        if (s.profitLoss.error != null) reload(ReportCard.ProfitLoss)
        if (s.cashflow.error != null) reload(ReportCard.Cashflow)
        if (s.top.error != null) reload(ReportCard.Products)
        if (s.inventory.error != null) reload(ReportCard.Inventory)
    }

    /** Stores a new period, forgets every period card and reloads them; the stock card stays. */
    private fun onPeriod(event: PeriodEvent) {
        if (!_uiState.reducePeriod(event, savedStateHandle)) return
        loader.cancel(ReportCard.Revenue, PREVIOUS, ReportCard.ProfitLoss, ReportCard.Cashflow, ReportCard.Products)
        _uiState.update {
            it.copy(
                revenue = ReportSection(), previousRevenue = ReportSection(),
                profitLoss = ReportSection(), cashflow = ReportSection(), top = ReportSection()
            )
        }
        if (core.started) PERIOD_CARDS.forEach(::reload)
    }

    private fun loadAll() = ReportCard.entries.forEach(::reload)

    private fun reload(card: ReportCard) = when (card) {
        ReportCard.Revenue -> {
            loader.load(card, { it.revenue }, { s, v -> s.copy(revenue = v) }) { s ->
                getRevenue(s.period.range, ReportPeriodRules.defaultGroupBy(s.period.range), PaymentFilter.ALL)
            }
            loader.load(PREVIOUS, { it.previousRevenue }, { s, v -> s.copy(previousRevenue = v) }) { s ->
                getRevenue(ReportPeriodRules.previous(s.period.range), RevenueGroupBy.MONTH, PaymentFilter.ALL)
            }
        }
        ReportCard.ProfitLoss -> loader.load(card, { it.profitLoss }, { s, v -> s.copy(profitLoss = v) }) { s ->
            getProfitLoss(s.period.range)
        }
        ReportCard.Cashflow -> loader.load(card, { it.cashflow }, { s, v -> s.copy(cashflow = v) }) { s ->
            getCashflow(s.period.range)
        }
        ReportCard.Products -> loader.load(card, { it.top }, { s, v -> s.copy(top = v) }) { s ->
            getTopProducts(s.period.range, ProductRank.QUANTITY)
        }
        ReportCard.Inventory -> loader.load(card, { it.inventory }, { s, v -> s.copy(inventory = v) }) {
            getInventory(null, false)
        }
    }

    private companion object {
        const val PREVIOUS = "previous_revenue"
        val PERIOD_CARDS = ReportCard.entries.filter { it != ReportCard.Inventory }
    }
}
