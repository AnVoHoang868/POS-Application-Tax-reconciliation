package com.pos.tax.reconciliation.ui.feature.reports.cashflow

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.reports.GetCashflowReportUseCase
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenCore
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.SectionLoader
import com.pos.tax.reconciliation.ui.feature.reports.initialPeriod
import com.pos.tax.reconciliation.ui.feature.reports.reducePeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/** Cash flow sub screen for the period carried in by navigation; the period can be changed here. */
@HiltViewModel
class CashflowViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    clock: AppClock,
    permissionChecker: PermissionChecker,
    private val getCashflow: GetCashflowReportUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(CashflowUiState(period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis()))))
    val uiState: StateFlow<CashflowUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) {
        _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::load, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: CashflowUiEvent) {
        when (event) {
            is CashflowUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is CashflowUiEvent.OnPeriod -> onPeriod(event.event)
            CashflowUiEvent.OnRetry -> load()
        }
    }

    private fun retryFailed() {
        if (_uiState.value.cashflow.error != null) load()
    }

    private fun onPeriod(event: PeriodEvent) {
        if (!_uiState.reducePeriod(event, savedStateHandle)) return
        loader.cancel(KEY)
        _uiState.update { it.copy(cashflow = ReportSection()) }
        if (core.started) load()
    }

    private fun load() = loader.load(KEY, { it.cashflow }, { s, v -> s.copy(cashflow = v) }) { s -> getCashflow(s.period.range) }

    private companion object {
        const val KEY = "cashflow"
    }
}
