package com.pos.tax.reconciliation.ui.feature.reports.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.usecase.reports.GetInventoryValuationUseCase
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportScreenCore
import com.pos.tax.reconciliation.ui.feature.reports.ReportSection
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import com.pos.tax.reconciliation.ui.feature.reports.toReportError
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
 * Stock valuation sub screen. The first page replaces the list; a later page appends to it and keeps the totals of the
 * newest answer. A failed reload with data on screen only warns; a failed first load is the screen's blocking error.
 */
@HiltViewModel
class InventoryViewModel @Inject constructor(
    permissionChecker: PermissionChecker,
    private val getInventory: GetInventoryValuationUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(InventoryUiState())
    val uiState: StateFlow<InventoryUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReportsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var job: Job? = null
    private var searchJob: Job? = null
    private val core = ReportScreenCore(viewModelScope, _uiState, permissionChecker, onReady = { load(more = false) }, onBackOnline = ::retryFailed)

    init {
        core.start()
    }

    fun onEvent(event: InventoryUiEvent) {
        when (event) {
            is InventoryUiEvent.OnConnectivityChanged -> core.onConnectivity(event.online)
            is InventoryUiEvent.OnFilterChanged -> {
                if (event.filter == _uiState.value.filter) return
                searchJob?.cancel()
                _uiState.update { it.copy(filter = event.filter, inventory = ReportSection()) }
                load(more = false)
            }
            is InventoryUiEvent.OnSearchChanged -> {
                _uiState.update { it.copy(search = event.query) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    load(more = false)
                }
            }
            InventoryUiEvent.OnRetry -> load(more = false)
            InventoryUiEvent.OnLoadMore -> load(more = true)
        }
    }

    private fun retryFailed() {
        if (_uiState.value.inventory.error != null) load(more = false)
    }

    private fun load(more: Boolean) {
        val s = _uiState.value
        val cursor = if (more) s.inventory.data?.nextCursor else null
        if (more && (cursor == null || s.loadingMore || s.inventory.isLoading)) return
        job?.cancel()
        _uiState.update {
            if (more) it.copy(loadingMore = true, moreFailed = false)
            else it.copy(inventory = it.inventory.copy(isLoading = true, error = null), loadingMore = false, moreFailed = false)
        }
        job = viewModelScope.launch {
            when (val result = getInventory(cursor, s.filter, s.search)) {
                is AppResult.Success -> _uiState.update { cur ->
                    val previous = if (more) cur.inventory.data?.items.orEmpty() else emptyList()
                    cur.copy(inventory = ReportSection(result.data.copy(items = previous + result.data.items)), loadingMore = false)
                }
                is AppResult.Failure -> onFailure(more, result)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onFailure(more: Boolean, result: AppResult.Failure) {
        val hadData = _uiState.value.inventory.data != null
        _uiState.update {
            it.copy(
                inventory = it.inventory.copy(isLoading = false, error = if (hadData) null else result.error.toReportError()),
                loadingMore = false, moreFailed = more
            )
        }
        if (hadData && !more) _uiEffect.trySend(ReportsUiEffect.ShowMessage(ReportMessage.RefreshFailed))
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
