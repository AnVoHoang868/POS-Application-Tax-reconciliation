package com.pos.tax.reconciliation.ui.feature.reports.revenue

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
import com.pos.tax.reconciliation.domain.usecase.reports.GetRevenueReportUseCase
import com.pos.tax.reconciliation.ui.feature.reports.InvoicePager
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.SectionLoader
import com.pos.tax.reconciliation.ui.feature.reports.initialPeriod
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenCore
import com.pos.tax.reconciliation.ui.feature.reports.reducePeriod
import com.pos.tax.reconciliation.ui.feature.reports.reportInvoiceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Revenue sub screen: net revenue and its chart, then the completed invoices of the same period and payment method.
 * The payment filter applies to both; the search box only to the list (debounced); the bucket size only to the chart.
 */
@HiltViewModel
class RevenueViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    clock: AppClock,
    permissionChecker: PermissionChecker,
    private val getRevenue: GetRevenueReportUseCase,
    getInvoices: GetInvoicesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(RevenueUiState(period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis()))))
    val uiState: StateFlow<RevenueUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) {
        _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }
    private val pager = InvoicePager(viewModelScope, _uiState, getInvoices, { it.invoices }, { s, v -> s.copy(invoices = v) })
    private var searchJob: Job? = null
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::loadAll, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: RevenueUiEvent) {
        when (event) {
            is RevenueUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is RevenueUiEvent.OnPeriod -> onPeriod(event.event)
            is RevenueUiEvent.OnGroupBySelected -> {
                _uiState.update { it.copy(groupByOverride = event.groupBy) }
                loadRevenue()
            }
            is RevenueUiEvent.OnPaymentSelected -> {
                _uiState.update { it.copy(payment = event.payment, showFilterSheet = false) }
                loadRevenue()
                reloadInvoices()
            }
            RevenueUiEvent.OnOpenFilter -> _uiState.update { it.copy(showFilterSheet = true) }
            RevenueUiEvent.OnCloseFilter -> _uiState.update { it.copy(showFilterSheet = false) }
            is RevenueUiEvent.OnQueryChanged -> onQuery(event.query)
            RevenueUiEvent.OnRetryRevenue -> loadRevenue()
            RevenueUiEvent.OnRetryInvoices -> pager.retry()
            RevenueUiEvent.OnLoadMoreInvoices -> pager.loadMore()
        }
    }

    private fun loadAll() {
        loadRevenue()
        reloadInvoices()
    }

    private fun retryFailed() {
        val s = _uiState.value
        if (s.revenue.error != null) loadRevenue()
        if (s.invoices.error != null || s.invoices.moreFailed) pager.retry()
    }

    private fun onPeriod(event: PeriodEvent) {
        if (!_uiState.reducePeriod(event, savedStateHandle)) return
        loader.cancel(KEY_REVENUE)
        _uiState.update { it.copy(groupByOverride = null, revenue = ReportSection()) }
        if (core.started) loadAll()
    }

    private fun onQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            reloadInvoices()
        }
    }

    private fun loadRevenue() = loader.load(KEY_REVENUE, { it.revenue }, { s, v -> s.copy(revenue = v) }) { s ->
        getRevenue(s.period.range, s.groupBy, s.payment)
    }

    private fun reloadInvoices() {
        val s = _uiState.value
        pager.reload(reportInvoiceFilter(s.period.range, s.query, s.payment))
    }

    private companion object {
        const val KEY_REVENUE = "revenue"
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
