package com.pos.tax.reconciliation.ui.feature.products

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.product.GetCategoriesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductsUseCase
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

@HiltViewModel
class ProductsViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getProducts: GetProductsUseCase,
    private val getCategories: GetCategoriesUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ProductsUiState(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE))
    )
    val uiState: StateFlow<ProductsUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ProductsUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: ProductsUiEvent) {
        when (event) {
            // Quay lại từ màn thêm/sửa/chi tiết thì tải lại để thấy thay đổi.
            ProductsUiEvent.OnScreenResumed -> {
                loadCategories()
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            ProductsUiEvent.OnRefresh -> reload(showSpinner = true)
            is ProductsUiEvent.OnQueryChanged -> {
                _uiState.update { it.copy(filter = it.filter.copy(query = event.value)) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    reload(showSpinner = false)
                }
            }
            is ProductsUiEvent.OnCategorySelected -> applyFilter { it.copy(categoryId = event.categoryId) }
            is ProductsUiEvent.OnTypeSelected -> applyFilter { it.copy(productType = event.type) }
            ProductsUiEvent.OnToggleLowStock -> applyFilter { it.copy(lowStock = !it.lowStock) }
            ProductsUiEvent.OnToggleNearExpiry -> applyFilter { it.copy(nearExpiry = !it.nearExpiry) }
            ProductsUiEvent.OnClearFilters -> applyFilter {
                it.copy(categoryId = null, productType = null, lowStock = false, nearExpiry = false)
            }
            ProductsUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun applyFilter(
        transform: (com.pos.tax.reconciliation.domain.model.product.ProductFilter) ->
        com.pos.tax.reconciliation.domain.model.product.ProductFilter
    ) {
        _uiState.update { it.copy(filter = transform(it.filter)) }
        reload(showSpinner = true)
    }

    private fun loadCategories() {
        viewModelScope.launch {
            val result = getCategories()
            if (result is AppResult.Success) {
                _uiState.update { it.copy(categories = result.data.filter { c -> c.isActive }) }
            }
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = showSpinner, loadError = null)
            }
            when (val result = getProducts(_uiState.value.filter, null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        products = result.data.items,
                        nextCursor = result.data.nextCursor,
                        total = result.data.total
                    )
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
            when (val result = getProducts(state.filter, cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        products = it.products + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(ProductsUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
