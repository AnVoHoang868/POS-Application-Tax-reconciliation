package com.pos.tax.reconciliation.ui.feature.cashbook.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.util.TextInput
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookErrorCode
import com.pos.tax.reconciliation.domain.usecase.cashbook.GetExpenseUseCase
import com.pos.tax.reconciliation.domain.usecase.cashbook.VoidExpenseUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_ID
import com.pos.tax.reconciliation.ui.feature.cashbook.loadErrorRes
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
 * M9-S3 và M9-S4: chi tiết phiếu và hộp hủy phiếu. Nút "Hủy phiếu" chỉ dựng khi có cờ account.manage
 * (ADMIN) và phiếu còn ACTIVE. Phiếu không bao giờ hiện số dư (D-10).
 */
@HiltViewModel
class ExpenseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val tokenManager: TokenManager,
    private val getExpense: GetExpenseUseCase,
    private val voidExpense: VoidExpenseUseCase
) : ViewModel() {

    private val expenseId: String = checkNotNull(savedStateHandle[ARG_EXPENSE_ID])

    private val _uiState = MutableStateFlow(
        ExpenseDetailUiState(
            canVoidPermission = permissionChecker.canVoidExpense(),
            isReadOnly = permissionChecker.subscriptionReadOnly.value
        )
    )
    val uiState: StateFlow<ExpenseDetailUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ExpenseDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch {
            permissionChecker.subscriptionReadOnly.collect { ro -> _uiState.update { it.copy(isReadOnly = ro) } }
        }
        viewModelScope.launch {
            // Quyền có thể đổi giữa chừng (ADMIN thu hồi): nút biến mất theo cờ mới nhất.
            permissionChecker.permissions.collect {
                _uiState.update { it.copy(canVoidPermission = permissionChecker.canVoidExpense()) }
            }
        }
        load()
    }

    fun onEvent(event: ExpenseDetailUiEvent) {
        when (event) {
            ExpenseDetailUiEvent.OnRetry -> load()
            ExpenseDetailUiEvent.OnVoidClicked -> {
                if (_uiState.value.voidEnabled) _uiState.update { it.copy(voidDialog = VoidDialogState()) }
            }
            is ExpenseDetailUiEvent.OnVoidReasonChanged -> _uiState.update { state ->
                val dialog = state.voidDialog ?: return@update state
                if (dialog.isVoiding) return@update state
                state.copy(
                    voidDialog = dialog.copy(
                        reason = TextInput.sanitizeMultiLine(event.raw, MAX_REASON),
                        reasonError = null,
                        // Đổi lý do thì thoát trạng thái lỗi mạng/số dư để thử lại; "blocked" thì giữ.
                        errorRes = if (dialog.blocked) dialog.errorRes else null,
                        networkError = false
                    )
                )
            }
            ExpenseDetailUiEvent.OnVoidConfirm -> confirmVoid()
            ExpenseDetailUiEvent.OnVoidDismiss -> _uiState.update {
                if (it.voidDialog?.isVoiding == true) it else it.copy(voidDialog = null)
            }
            is ExpenseDetailUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadErrorRes = null, notFound = false, noPermission = false) }
            applyLoaded(getExpense(expenseId), silent = false)
        }
    }

    private fun applyLoaded(result: AppResult<com.pos.tax.reconciliation.domain.model.cashbook.Expense>, silent: Boolean) {
        when (result) {
            is AppResult.Success -> _uiState.update { it.copy(isLoading = false, expense = result.data) }
            is AppResult.Failure -> when (result.error.apiCode) {
                CashbookErrorCode.NOT_FOUND -> _uiState.update { it.copy(isLoading = false, notFound = true, expense = null, voidDialog = null) }
                CashbookErrorCode.PERMISSION_DENIED -> _uiState.update { it.copy(isLoading = false, noPermission = true, expense = null) }
                else -> if (!silent) _uiState.update {
                    it.copy(isLoading = false, loadErrorRes = result.error.loadErrorRes(R.string.m9_detail_load_error))
                } else _uiState.update { it.copy(isLoading = false) }
            }
            AppResult.Loading -> Unit
        }
    }

    private fun confirmVoid() {
        val state = _uiState.value
        val dialog = state.voidDialog ?: return
        val expense = state.expense ?: return
        // Chống bấm đúp: cờ isVoiding bật đồng bộ trước khi gọi mạng.
        if (dialog.isVoiding || dialog.blocked || !state.voidEnabled) return
        val reason = TextInput.trimmedOrNull(dialog.reason)
        if (reason == null) {
            _uiState.update { it.copy(voidDialog = dialog.copy(reasonError = R.string.m9_void_reason_err_required)) }
            return
        }
        _uiState.update {
            it.copy(voidDialog = dialog.copy(isVoiding = true, errorRes = null, reasonError = null, networkError = false))
        }
        viewModelScope.launch {
            when (val result = voidExpense(expense.id, reason)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(expense = result.data, voidDialog = null) }
                    _uiEffect.send(ExpenseDetailUiEffect.ShowVoided(result.data.code))
                }
                is AppResult.Failure -> onVoidFailure(result.error, expense.code)
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun onVoidFailure(error: AppError, code: String) {
        // Mọi lỗi khi hộp đang mở hiện TRONG hộp (Snackbar nằm sau hộp thoại nên người dùng không thấy).
        fun inDialog(block: (VoidDialogState) -> VoidDialogState) {
            _uiState.update { state ->
                val dialog = state.voidDialog ?: return@update state
                state.copy(voidDialog = block(dialog.copy(isVoiding = false)))
            }
        }
        when {
            error is AppError.Network || error is AppError.Unknown ->
                inDialog { it.copy(errorRes = R.string.m9_void_err_network, networkError = true) }
            else -> when (error.apiCode) {
                CashbookErrorCode.VALIDATION_FAILED -> inDialog { it.copy(reasonError = R.string.m9_void_reason_err_required) }
                // Không có số tiền hay số dư trong thông báo (BR-M9-14, D-3); không đọc details.
                CashbookErrorCode.BALANCE_INSUFFICIENT -> inDialog { it.copy(errorRes = R.string.m9_void_err_balance) }
                CashbookErrorCode.ACCOUNT_CLOSED -> inDialog { it.copy(errorRes = R.string.m9_void_err_closed, blocked = true) }
                CashbookErrorCode.STATE_CONFLICT -> inDialog { it.copy(errorRes = R.string.m9_void_err_conflict, blocked = true) }
                CashbookErrorCode.ALREADY_VOIDED -> onAlreadyVoided(error, code)
                CashbookErrorCode.PERMISSION_DENIED -> {
                    _uiState.update { it.copy(voidDialog = null, canVoidPermission = false) }
                    _uiEffect.send(ExpenseDetailUiEffect.ShowMessage(R.string.m9_permission_denied_snack))
                }
                CashbookErrorCode.SUBSCRIPTION_READ_ONLY -> {
                    permissionChecker.setSubscriptionReadOnly(true)
                    _uiState.update { it.copy(voidDialog = null) }
                }
                CashbookErrorCode.NOT_FOUND -> _uiState.update {
                    it.copy(voidDialog = null, notFound = true, expense = null)
                }
                else -> if (error is AppError.Api && error.httpStatus >= 500) {
                    // Không biết đã hủy chưa: cho thử lại; nếu đã hủy, máy chủ trả EXPENSE_ALREADY_VOIDED.
                    inDialog { it.copy(errorRes = R.string.m9_void_err_network, networkError = true) }
                } else {
                    inDialog { it.copy(errorRes = R.string.m9_void_err_generic) }
                }
            }
        }
    }

    /** Đã bị hủy (lần gửi trước thành công, hoặc người khác hủy): tải lại; do chính mình thì coi như thành công. */
    private suspend fun onAlreadyVoided(error: AppError, code: String) {
        _uiState.update { it.copy(voidDialog = null) }
        val reloaded = getExpense(expenseId)
        applyLoaded(reloaded, silent = true)
        val myId = tokenManager.getUserId()
        val voidedBy = (reloaded as? AppResult.Success)?.data?.voidedBy?.id
            ?: ((error as? AppError.Api)?.details?.get("voided_by") as? String)
        if (myId != null && voidedBy == myId) {
            _uiEffect.send(ExpenseDetailUiEffect.ShowVoided(code))
        } else {
            _uiEffect.send(ExpenseDetailUiEffect.ShowMessage(R.string.m9_detail_already_voided_other))
        }
    }

    private companion object {
        const val MAX_REASON = 500
    }
}
