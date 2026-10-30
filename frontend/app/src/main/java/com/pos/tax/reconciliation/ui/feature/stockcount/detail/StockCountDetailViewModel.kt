package com.pos.tax.reconciliation.ui.feature.stockcount.detail

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.StockCountErrorCode
import com.pos.tax.reconciliation.domain.usecase.stockcount.ApproveStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.CancelStockAdjustmentUseCase
import com.pos.tax.reconciliation.domain.usecase.stockcount.GetStockAdjustmentUseCase
import com.pos.tax.reconciliation.ui.feature.stockcount.ARG_ADJUSTMENT_ID
import com.pos.tax.reconciliation.ui.feature.stockcount.stockCountMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Chi tiết phiếu kiểm kê: xem, duyệt, hủy. Duyệt chỉ ghi bút toán chênh lệch tại thời điểm đếm,
 * không ghi đè tồn kho. Người không có quyền duyệt chỉ thấy số đã đếm (máy chủ không trả tồn hệ thống).
 */
@HiltViewModel
class StockCountDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val tokenManager: TokenManager,
    private val getAdjustment: GetStockAdjustmentUseCase,
    private val approveAdjustment: ApproveStockAdjustmentUseCase,
    private val cancelAdjustment: CancelStockAdjustmentUseCase
) : ViewModel() {

    private val adjustmentId: String = checkNotNull(savedStateHandle[ARG_ADJUSTMENT_ID])

    private val _uiState = MutableStateFlow(
        StockCountDetailUiState(canApprove = permissionChecker.has(Permissions.STOCK_ADJUST_APPROVE))
    )
    val uiState: StateFlow<StockCountDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canApprove = permissionChecker.has(Permissions.STOCK_ADJUST_APPROVE)) }
    }

    private val _uiEffect = Channel<StockCountDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        // Mã người dùng hiện tại để biết có phải người lập phiếu (được sửa/hủy phiếu nháp của mình).
        viewModelScope.launch {
            val userId = tokenManager.getUserId()
            _uiState.update { it.copy(currentUserId = userId) }
        }
    }

    fun onEvent(event: StockCountDetailUiEvent) {
        when (event) {
            StockCountDetailUiEvent.OnScreenResumed -> load(showSpinner = _uiState.value.adjustment == null)
            StockCountDetailUiEvent.OnRefresh -> load(showSpinner = true)
            StockCountDetailUiEvent.OnApproveClick ->
                if (_uiState.value.canApproveNow) setDialog(StockCountDetailDialog.Approve)
            StockCountDetailUiEvent.OnConfirmApprove ->
                act(R.string.stockcount_detail_approved_done) { approveAdjustment(adjustmentId) }
            StockCountDetailUiEvent.OnCancelClick ->
                if (_uiState.value.canCancel) setDialog(StockCountDetailDialog.Cancel)
            is StockCountDetailUiEvent.OnConfirmCancel -> {
                val reason = event.reason.trim().takeIf { it.isNotEmpty() }
                act(R.string.stockcount_detail_cancelled_done) { cancelAdjustment(adjustmentId, reason) }
            }
            StockCountDetailUiEvent.OnDialogDismiss -> if (!_uiState.value.isActing) setDialog(StockCountDetailDialog.None)
        }
    }

    private fun setDialog(dialog: StockCountDetailDialog) = _uiState.update { it.copy(dialog = dialog) }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, loadError = null) }
            when (val result = getAdjustment(adjustmentId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, adjustment = result.data) }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = result.error.displayMessage)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Chạy duyệt/hủy rồi cập nhật theo phiếu máy chủ trả về. Phiếu đã được xử lý nơi khác thì tải lại. */
    private fun act(@StringRes successRes: Int, block: suspend () -> AppResult<StockAdjustment>) {
        if (_uiState.value.isActing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isActing = true) }
            when (val result = block()) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(isActing = false, adjustment = result.data, dialog = StockCountDetailDialog.None)
                    }
                    _uiEffect.send(StockCountDetailUiEffect.ShowMessageRes(successRes))
                }
                is AppResult.Failure -> {
                    val error = result.error
                    val notDraft = error.apiCode == StockCountErrorCode.NOT_DRAFT
                    _uiState.update {
                        it.copy(
                            isActing = false,
                            dialog = if (notDraft) StockCountDetailDialog.None else it.dialog
                        )
                    }
                    val res = error.stockCountMessageRes()
                    _uiEffect.send(
                        if (res != null) StockCountDetailUiEffect.ShowMessageRes(res)
                        else StockCountDetailUiEffect.ShowMessage(error.displayMessage)
                    )
                    if (notDraft) load(showSpinner = false)
                }
                AppResult.Loading -> _uiState.update { it.copy(isActing = false) }
            }
        }
    }
}
