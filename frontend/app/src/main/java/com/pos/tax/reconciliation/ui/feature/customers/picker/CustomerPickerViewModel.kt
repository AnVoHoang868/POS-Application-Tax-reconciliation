package com.pos.tax.reconciliation.ui.feature.customers.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.usecase.customer.GetCustomersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tìm và chọn khách hàng đang hoạt động; dùng ở màn bán hàng (M5). */
@HiltViewModel
class CustomerPickerViewModel @Inject constructor(
    private val getCustomers: GetCustomersUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomerPickerUiState())
    val uiState: StateFlow<CustomerPickerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null

    fun onEvent(event: CustomerPickerUiEvent) {
        when (event) {
            CustomerPickerUiEvent.OnShown -> reload(showSpinner = _uiState.value.customers.isEmpty())
            is CustomerPickerUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            CustomerPickerUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun filterOf(query: String) = CustomerFilter(query = query, status = "ACTIVE")

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getCustomers(filterOf(_uiState.value.query), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, customers = result.data.items, nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.message) }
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
            when (val result = getCustomers(filterOf(state.query), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        customers = it.customers + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoadingMore = false) }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
