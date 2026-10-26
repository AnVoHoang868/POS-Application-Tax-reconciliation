package com.pos.tax.reconciliation.ui.feature.supplier_debts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetSupplierDebtsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SupplierDebtsViewModel @Inject constructor(
    private val getDebts: GetSupplierDebtsUseCase,
    private val getSummary: GetDebtSummaryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(SupplierDebtsUiState())
    val uiState: StateFlow<SupplierDebtsUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<SupplierDebtsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: SupplierDebtsUiEvent) {
        when (event) {
            // Quay lại từ màn chi tiết (vừa trả nợ) thì tải lại để số liệu luôn mới.
            SupplierDebtsUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            SupplierDebtsUiEvent.OnRefresh -> reload(showSpinner = true)
            is SupplierDebtsUiEvent.OnFilterSelected -> {
                _uiState.update { it.copy(quickFilter = event.filter) }
                reload(showSpinner = true)
            }
            is SupplierDebtsUiEvent.OnSupplierSelected -> {
                _uiState.update { it.copy(supplierFilter = event.supplier) }
                reload(showSpinner = true)
            }
            SupplierDebtsUiEvent.OnClearSupplier -> {
                _uiState.update { it.copy(supplierFilter = null) }
                reload(showSpinner = true)
            }
            SupplierDebtsUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            val filter = _uiState.value.toFilter()
            val (summary, list) = coroutineScope {
                val s = async { getSummary() }
                val l = async { getDebts(filter, null) }
                s.await() to l.await()
            }
            if (summary is AppResult.Success) _uiState.update { it.copy(summary = summary.data) }
            when (list) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        debts = list.data.items,
                        nextCursor = list.data.nextCursor,
                        total = list.data.total
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = list.error.displayMessage) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadMore() {
        val state = _uiState.value
        val cursor = state.nextCursor ?: return
        if (state.isLoadingMore || state.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            when (val result = getDebts(state.toFilter(), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        debts = it.debts + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(SupplierDebtsUiEffect.ShowToast(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
