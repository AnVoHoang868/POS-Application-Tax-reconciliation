package com.pos.tax.reconciliation.ui.feature.stockcount.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentFilter
import com.pos.tax.reconciliation.domain.usecase.stockcount.GetStockAdjustmentsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Danh sách phiếu kiểm kê: phân trang theo con trỏ, lọc theo trạng thái. */
@HiltViewModel
class StockCountListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getAdjustments: GetStockAdjustmentsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        StockCountListUiState(
            canCreate = permissionChecker.has(Permissions.STOCK_COUNT),
            canApprove = permissionChecker.has(Permissions.STOCK_ADJUST_APPROVE)
        )
    )
    val uiState: StateFlow<StockCountListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canCreate = permissionChecker.has(Permissions.STOCK_COUNT), canApprove = permissionChecker.has(Permissions.STOCK_ADJUST_APPROVE)) }
    }

    private val _uiEffect = Channel<StockCountListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: StockCountListUiEvent) {
        when (event) {
            StockCountListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            StockCountListUiEvent.OnRefresh -> reload(showSpinner = true)
            is StockCountListUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                reload(showSpinner = true)
            }
            StockCountListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getAdjustments(AdjustmentFilter(status = _uiState.value.status), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, items = result.data.items, nextCursor = result.data.nextCursor)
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
            when (val result = getAdjustments(AdjustmentFilter(status = state.status), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        items = it.items + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(StockCountListUiEffect.ShowMessage(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
