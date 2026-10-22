package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tìm hàng hóa để thêm vào phiếu nhập. Chỉ hàng hóa (GOODS): dịch vụ và combo không nhập kho. */
@HiltViewModel
class ProductPickerViewModel @Inject constructor(
    private val getProducts: GetProductsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductPickerUiState())
    val uiState: StateFlow<ProductPickerUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null

    fun onEvent(event: ProductPickerUiEvent) {
        when (event) {
            ProductPickerUiEvent.OnShown -> reload(showSpinner = _uiState.value.products.isEmpty())
            is ProductPickerUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(query = event.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            ProductPickerUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun filterOf(query: String) = ProductFilter(query = query.trim(), productType = ProductType.GOODS)

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getProducts(filterOf(_uiState.value.query), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, products = result.data.items, nextCursor = result.data.nextCursor)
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
            when (val result = getProducts(filterOf(state.query), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        products = it.products + result.data.items,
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
