package com.pos.tax.reconciliation.ui.feature.reports.profitloss

import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.pos.tax.reconciliation.domain.model.reports.ReportPeriodRules
import com.pos.tax.reconciliation.core.result.AppResult
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.usecase.reports.GetProfitLossUseCase
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.SectionLoader
import com.pos.tax.reconciliation.ui.feature.reports.initialPeriod
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenCore
import com.pos.tax.reconciliation.ui.feature.reports.reducePeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/** Profit and loss sub screen (M11-R4) for the period carried in by navigation; the period can be changed here. */
@HiltViewModel
class ProfitLossViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    clock: AppClock,
    permissionChecker: PermissionChecker,
    private val getProfitLoss: GetProfitLossUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfitLossUiState(period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis()))))
    val uiState: StateFlow<ProfitLossUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) {
        _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }
    private var previousJob: Job? = null
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::load, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: ProfitLossUiEvent) {
        when (event) {
            is ProfitLossUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is ProfitLossUiEvent.OnPeriod -> onPeriod(event.event)
            ProfitLossUiEvent.OnRetry -> load()
        }
    }

    private fun retryFailed() {
        if (_uiState.value.profitLoss.error != null) load()
    }

    private fun onPeriod(event: PeriodEvent) {
        if (!_uiState.reducePeriod(event, savedStateHandle)) return
        loader.cancel(KEY)
        previousJob?.cancel()
        _uiState.update { it.copy(profitLoss = ReportSection(), previous = null) }
        if (core.started) load()
    }

    private fun load() {
        loader.load(KEY, { it.profitLoss }, { s, v -> s.copy(profitLoss = v) }) { s -> getProfitLoss(s.period.range) }
        loadPrevious()
    }

    /** Best effort: a failure only means no comparison line, so it never raises an error or a message. */
    private fun loadPrevious() {
        previousJob?.cancel()
        val range = ReportPeriodRules.previous(_uiState.value.period.range)
        previousJob = viewModelScope.launch {
            val result = runCatching { getProfitLoss(range) }.getOrNull()
            if (result is AppResult.Success) _uiState.update { it.copy(previous = result.data) }
        }
    }

    private companion object {
        const val KEY = "profit_loss"
    }
}
