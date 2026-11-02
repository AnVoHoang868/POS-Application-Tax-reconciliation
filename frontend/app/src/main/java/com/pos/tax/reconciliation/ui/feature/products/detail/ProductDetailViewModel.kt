package com.pos.tax.reconciliation.ui.feature.products.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.product.DeleteProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetBatchesUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetProductUseCase
import com.pos.tax.reconciliation.domain.usecase.product.GetStockMovementsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val ARG_DETAIL_PRODUCT_ID = "productId"

@HiltViewModel
class ProductDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getProduct: GetProductUseCase,
    private val getBatches: GetBatchesUseCase,
    private val getMovements: GetStockMovementsUseCase,
    private val deleteProduct: DeleteProductUseCase
) : ViewModel() {

    private val productId: String = checkNotNull(savedStateHandle[ARG_DETAIL_PRODUCT_ID])

    private val _uiState = MutableStateFlow(
        ProductDetailUiState(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE))
    )
    val uiState: StateFlow<ProductDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canWrite = permissionChecker.has(Permissions.PRODUCT_WRITE)) }
    }

    private val _uiEffect = Channel<ProductDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstLoadDone = false

    fun onEvent(event: ProductDetailUiEvent) {
        when (event) {
            ProductDetailUiEvent.OnScreenResumed -> {
                load(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            ProductDetailUiEvent.OnRetry -> load(showSpinner = true)
            ProductDetailUiEvent.OnLoadMoreMovements -> loadMovements(reset = false)
            ProductDetailUiEvent.OnDeleteClick -> _uiState.update { it.copy(confirmDelete = true) }
            ProductDetailUiEvent.OnConfirmDelete -> delete()
            ProductDetailUiEvent.OnDismissDialog ->
                if (!_uiState.value.isDeleting) _uiState.update { it.copy(confirmDelete = false) }
        }
    }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getProduct(productId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, product = result.data, loadError = null) }
                    // Lô hàng và sổ kho chỉ dành cho người có product.write (máy chủ từ chối với người khác).
                    if (_uiState.value.canWrite) {
                        loadBatches()
                        loadMovements(reset = true)
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    if (it.product == null) it.copy(isLoading = false, loadError = result.error.message)
                    else it.copy(isLoading = false)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun loadBatches() {
        viewModelScope.launch {
            val result = getBatches(productId)
            if (result is AppResult.Success) _uiState.update { it.copy(batches = result.data) }
        }
    }

    private fun loadMovements(reset: Boolean) {
        val state = _uiState.value
        if (state.isLoadingMovements) return
        val cursor = if (reset) null else state.movementsCursor ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMovements = true) }
            when (val result = getMovements(productId, cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMovements = false,
                        movements = if (reset) result.data.items else it.movements + result.data.items,
                        movementsCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMovements = false) }
                    _uiEffect.send(ProductDetailUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun delete() {
        if (_uiState.value.isDeleting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            when (val result = deleteProduct(productId)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(ProductDetailUiEffect.ShowToast(context.getString(R.string.m2_detail_deleted)))
                    _uiEffect.send(ProductDetailUiEffect.Deleted)
                }
                is AppResult.Failure -> {
                    // Ví dụ PRODUCT_HAS_STOCK: giữ nguyên màn và báo lý do của máy chủ.
                    _uiState.update { it.copy(isDeleting = false, confirmDelete = false) }
                    _uiEffect.send(ProductDetailUiEffect.ShowToast(result.error.message))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
