package com.pos.tax.reconciliation.ui.feature.reports.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.reports.ProductRank
import com.pos.tax.reconciliation.domain.usecase.reports.GetTopProductsUseCase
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

/** Top products sub screen: ranking by quantity, revenue or (with `product.write`) profit; the top 10 for the period. */
@HiltViewModel
class ProductsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    clock: AppClock,
    permissionChecker: PermissionChecker,
    private val getTopProducts: GetTopProductsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductsUiState(period = savedStateHandle.initialPeriod(VnDate.fromMillis(clock.nowMillis()))))
    val uiState: StateFlow<ProductsUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val loader = SectionLoader(viewModelScope, _uiState) {
        _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = ::load, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: ProductsUiEvent) {
        when (event) {
            is ProductsUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is ProductsUiEvent.OnPeriod -> onPeriod(event.event)
            is ProductsUiEvent.OnRankSelected -> selectRank(event.rank)
            ProductsUiEvent.OnRetry -> load()
        }
    }

    private fun retryFailed() {
        if (_uiState.value.top.error != null) load()
    }

    private fun onPeriod(event: PeriodEvent) {
        if (!_uiState.reducePeriod(event, savedStateHandle)) return
        loader.cancel(KEY)
        _uiState.update { it.copy(top = ReportSection()) }
        if (core.started) load()
    }

    private fun selectRank(rank: ProductRank) {
        if (rank !in _uiState.value.ranks) return
        _uiState.update { it.copy(rank = rank, top = ReportSection()) }
        load()
    }

    private fun load() = loader.load(KEY, { it.top }, { s, v -> s.copy(top = v) }) { s -> getTopProducts(s.period.range, s.rank) }

    private companion object {
        const val KEY = "top_products"
    }
}
