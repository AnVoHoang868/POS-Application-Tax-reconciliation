package com.pos.tax.reconciliation.ui.feature.returns.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.returns.ReturnFilter
import com.pos.tax.reconciliation.domain.usecase.returns.GetReturnsUseCase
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

/** Danh sách phiếu trả hàng. Phạm vi xem do máy chủ quyết định. */
@HiltViewModel
class ReturnListViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getReturns: GetReturnsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReturnListUiState(canApprove = permissionChecker.has(Permissions.RETURN_APPROVE))
    )
    val uiState: StateFlow<ReturnListUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canApprove = permissionChecker.has(Permissions.RETURN_APPROVE)) }
    }

    private val _uiEffect = Channel<ReturnListUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var firstLoadDone = false

    fun onEvent(event: ReturnListUiEvent) {
        when (event) {
            // Quay lại từ chi tiết thì tải lại để thấy trạng thái mới (đã duyệt/từ chối).
            ReturnListUiEvent.OnScreenResumed -> {
                reload(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            ReturnListUiEvent.OnRefresh -> reload(showSpinner = true)
            is ReturnListUiEvent.OnStatusSelected -> {
                _uiState.update { it.copy(status = event.status) }
                reload(showSpinner = true)
            }
            ReturnListUiEvent.OnLoadMore -> loadMore()
        }
    }

    private fun reload(showSpinner: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, isLoadingMore = false, loadError = null) }
            when (val result = getReturns(ReturnFilter(status = _uiState.value.status), null)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, returns = result.data.items, nextCursor = result.data.nextCursor)
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = result.error.displayMessage)
                }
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
            when (val result = getReturns(ReturnFilter(status = state.status), cursor)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        returns = it.returns + result.data.items,
                        nextCursor = result.data.nextCursor
                    )
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _uiEffect.send(ReturnListUiEffect.ShowMessage(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }
}
