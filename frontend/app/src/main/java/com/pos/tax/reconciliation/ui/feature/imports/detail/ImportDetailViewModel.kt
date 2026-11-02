package com.pos.tax.reconciliation.ui.feature.imports.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.usecase.importreceipt.CancelImportReceiptUseCase
import com.pos.tax.reconciliation.domain.usecase.importreceipt.GetImportReceiptUseCase
import com.pos.tax.reconciliation.ui.feature.imports.ARG_RECEIPT_ID
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_CANCEL_REASON_MAX_LENGTH
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ImportDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getReceipt: GetImportReceiptUseCase,
    private val cancelReceipt: CancelImportReceiptUseCase
) : ViewModel() {

    private val receiptId: String = checkNotNull(savedStateHandle.get<String>(ARG_RECEIPT_ID))

    private val _uiState = MutableStateFlow(
        ImportDetailUiState(canCancel = permissionChecker.has(Permissions.IMPORT_CREATE))
    )
    val uiState: StateFlow<ImportDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canCancel = permissionChecker.has(Permissions.IMPORT_CREATE)) }
    }

    private val _uiEffect = Channel<ImportDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstLoadDone = false

    fun onEvent(event: ImportDetailUiEvent) {
        when (event) {
            ImportDetailUiEvent.OnScreenResumed -> {
                load(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            ImportDetailUiEvent.OnRetry -> load(showSpinner = true)
            ImportDetailUiEvent.OnCancelClick ->
                if (_uiState.value.canShowCancelButton) {
                    _uiState.update { it.copy(showCancelDialog = true, cancelReason = "") }
                }
            is ImportDetailUiEvent.OnReasonChanged ->
                _uiState.update { it.copy(cancelReason = event.value.take(IMPORT_CANCEL_REASON_MAX_LENGTH)) }
            ImportDetailUiEvent.OnConfirmCancel -> cancel()
            ImportDetailUiEvent.OnDismissCancel ->
                if (!_uiState.value.isCancelling) _uiState.update { it.copy(showCancelDialog = false) }
            ImportDetailUiEvent.OnDismissBlocked -> _uiState.update { it.copy(cancelBlock = null) }
        }
    }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getReceipt(receiptId)) {
                is AppResult.Success ->
                    _uiState.update { it.copy(isLoading = false, detail = result.data, loadError = null) }
                is AppResult.Failure -> _uiState.update {
                    if (it.detail == null) it.copy(isLoading = false, loadError = result.error.message)
                    else it.copy(isLoading = false)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun cancel() {
        val state = _uiState.value
        if (!state.canConfirmCancel || !state.canShowCancelButton) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCancelling = true) }
            when (val result = cancelReceipt(receiptId, state.cancelReason.trim())) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isCancelling = false, showCancelDialog = false, cancelReason = "") }
                    _uiEffect.send(ImportDetailUiEffect.Cancelled)
                    load(showSpinner = false)
                }
                is AppResult.Failure -> handleCancelFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun handleCancelFailure(error: AppError) {
        when (error.apiCode) {
            // Không hủy được: giải thích bằng hộp thoại thay vì một dòng thông báo thoáng qua.
            "IMPORT_CANNOT_CANCEL" -> {
                val reason = ((error as? AppError.Api)?.details?.get("reason") as? String)
                _uiState.update {
                    it.copy(isCancelling = false, showCancelDialog = false, cancelBlock = ImportCancelBlock.fromCode(reason))
                }
            }
            // Phiếu đã hủy ở nơi khác: tải lại để thấy trạng thái thật.
            "STATE_CONFLICT" -> {
                _uiState.update { it.copy(isCancelling = false, showCancelDialog = false) }
                _uiEffect.send(ImportDetailUiEffect.ShowToast(error.displayMessage))
                load(showSpinner = false)
            }
            else -> {
                _uiState.update { it.copy(isCancelling = false) }
                _uiEffect.send(ImportDetailUiEffect.ShowToast(error.displayMessage))
            }
        }
    }
}
