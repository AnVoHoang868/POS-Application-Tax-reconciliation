package com.pos.tax.reconciliation.ui.feature.returns.detail

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.usecase.returns.ApproveReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.GetReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.RejectReturnUseCase
import com.pos.tax.reconciliation.ui.feature.returns.returnErrorRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Chi tiết phiếu trả; người có quyền duyệt (khác người lập) duyệt hoặc từ chối phiếu chờ duyệt. */
@HiltViewModel
class ReturnDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getReturn: GetReturnUseCase,
    private val approveReturn: ApproveReturnUseCase,
    private val rejectReturn: RejectReturnUseCase
) : ViewModel() {

    private val returnId: String = checkNotNull(savedStateHandle[ARG_RETURN_ID])

    private val _uiState = MutableStateFlow(
        ReturnDetailUiState(canApprove = permissionChecker.has(Permissions.RETURN_APPROVE))
    )
    val uiState: StateFlow<ReturnDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canApprove = permissionChecker.has(Permissions.RETURN_APPROVE)) }
    }

    private val _uiEffect = Channel<ReturnDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        load()
    }

    fun onEvent(event: ReturnDetailUiEvent) {
        when (event) {
            ReturnDetailUiEvent.OnRetry -> load()
            ReturnDetailUiEvent.OnApproveClick -> _uiState.update { it.copy(showApproveDialog = true) }
            ReturnDetailUiEvent.OnApproveConfirm -> approve()
            ReturnDetailUiEvent.OnRejectClick -> _uiState.update { it.copy(showRejectDialog = true, rejectReason = "") }
            is ReturnDetailUiEvent.OnRejectReasonChanged ->
                _uiState.update { it.copy(rejectReason = event.value.take(MAX_REASON_LENGTH)) }
            ReturnDetailUiEvent.OnRejectConfirm -> reject()
            ReturnDetailUiEvent.OnDismissDialog -> {
                if (!_uiState.value.isActing) {
                    _uiState.update { it.copy(showApproveDialog = false, showRejectDialog = false) }
                }
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getReturn(returnId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, order = result.data) }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.displayMessage) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun approve() {
        if (_uiState.value.isActing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isActing = true) }
            handleResult(approveReturn(returnId), R.string.returns_detail_approved_ok)
        }
    }

    private fun reject() {
        val state = _uiState.value
        val reason = state.rejectReason.trim()
        if (state.isActing || reason.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isActing = true) }
            handleResult(rejectReturn(returnId, reason), R.string.returns_detail_rejected_ok)
        }
    }

    private suspend fun handleResult(result: AppResult<ReturnOrder>, @StringRes successRes: Int) {
        when (result) {
            is AppResult.Success -> {
                _uiState.update {
                    it.copy(isActing = false, showApproveDialog = false, showRejectDialog = false, order = result.data)
                }
                _uiEffect.send(ReturnDetailUiEffect.ShowMessageRes(successRes))
            }
            is AppResult.Failure -> {
                _uiState.update { it.copy(isActing = false, showApproveDialog = false, showRejectDialog = false) }
                _uiEffect.send(errorEffect(result.error))
            }
            AppResult.Loading -> Unit
        }
    }

    private fun errorEffect(error: AppError): ReturnDetailUiEffect =
        error.returnErrorRes()?.let { ReturnDetailUiEffect.ShowMessageRes(it) }
            ?: ReturnDetailUiEffect.ShowMessage(error.displayMessage)

    private companion object {
        const val MAX_REASON_LENGTH = 200
    }
}
