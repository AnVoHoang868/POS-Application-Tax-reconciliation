package com.pos.tax.reconciliation.ui.feature.pos.invoices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoicesUseCase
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

/** Danh sách hóa đơn bán hàng. Phạm vi (STAFF chỉ thấy hóa đơn của mình) do máy chủ quyết định. */
@HiltViewModel
class InvoiceListViewModel @Inject constructor(
    private val getInvoices: GetInvoicesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(InvoiceListUiState())
    val uiState: StateFlow<InvoiceListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<InvoiceListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: InvoiceListUiEvent) {
        when (event) {
            // Quay lại từ chi tiết thì tải lại để thấy trạng thái mới (đã xác nhận/hủy).
            InvoiceListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            InvoiceListUiEvent.OnRefresh -> reload(showSpinner = true)
            is InvoiceListUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is InvoiceListUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                reload(showSpinner = true)
            }
            InvoiceListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun filterOf(state: InvoiceListUiState) = InvoiceFilter(query = state.query.trim(), status = state.status)

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getInvoices(filterOf(_uiState.value), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        invoices = result.data.items,
                        nextCursor = result.data.nextCursor,
                        total = result.data.total
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.displayMessage) }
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
            when (val result = getInvoices(filterOf(state), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        invoices = it.invoices + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(InvoiceListUiEffect.ShowMessage(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
