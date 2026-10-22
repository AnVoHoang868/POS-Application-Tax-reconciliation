package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter
import com.pos.tax.reconciliation.domain.usecase.supplier.GetSuppliersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tìm và chọn nhà cung cấp đang hợp tác khi lập phiếu nhập (nhà cung cấp ngừng hợp tác bị máy chủ từ chối). */
@HiltViewModel
class SupplierPickerViewModel @Inject constructor(
    private val getSuppliers: GetSuppliersUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(SupplierPickerUiState())
    val uiState: StateFlow<SupplierPickerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null

    fun onEvent(event: SupplierPickerUiEvent) {
        when (event) {
            SupplierPickerUiEvent.OnShown -> reload(showSpinner = _uiState.value.suppliers.isEmpty())
            is SupplierPickerUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            SupplierPickerUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun filterOf(query: String) = SupplierFilter(query = query.trim(), status = "ACTIVE")

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getSuppliers(filterOf(_uiState.value.query), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, suppliers = result.data.items, nextCursor = result.data.nextCursor)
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
            when (val result = getSuppliers(filterOf(state.query), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        suppliers = it.suppliers + result.data.items,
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
