package com.pos.tax.reconciliation.ui.feature.supplier_debts.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.supplierdebt.PayDebtParams
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetDebtPayAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.GetSupplierDebtUseCase
import com.pos.tax.reconciliation.domain.usecase.supplierdebt.PaySupplierDebtUseCase
import com.pos.tax.reconciliation.ui.feature.supplier_debts.ARG_DEBT_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MAX_AMOUNT_DIGITS = 13
private const val MAX_NOTE_LENGTH = 1000

@HiltViewModel
class SupplierDebtDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getDebt: GetSupplierDebtUseCase,
    private val getAccounts: GetDebtPayAccountsUseCase,
    private val payDebt: PaySupplierDebtUseCase
) : ViewModel() {

    private val debtId: String = checkNotNull(savedStateHandle.get<String>(ARG_DEBT_ID))

    private val _uiState = MutableStateFlow(SupplierDebtDetailUiState())
    val uiState: StateFlow<SupplierDebtDetailUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<SupplierDebtDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstLoadDone = false

    // Idempotency: id đợt trả giữ nguyên khi gửi lại đúng nội dung sau lỗi mạng (máy chủ có thể đã ghi nhận),
    // đổi nội dung thì phải sinh id mới.
    private var pendingPaymentId: String? = null
    private var pendingKey: Triple<Long, String, String>? = null

    fun onEvent(event: SupplierDebtDetailUiEvent) {
        when (event) {
            SupplierDebtDetailUiEvent.OnScreenResumed -> {
                load(showSpinner = !firstLoadDone)
                firstLoadDone = true
            }
            SupplierDebtDetailUiEvent.OnRetry -> load(showSpinner = true)
            SupplierDebtDetailUiEvent.OnPayClick -> openPay()
            SupplierDebtDetailUiEvent.OnPayDismiss ->
                if (_uiState.value.pay?.isSubmitting != true) _uiState.update { it.copy(pay = null) }
            is SupplierDebtDetailUiEvent.OnAmountChanged -> updatePay {
                it.copy(amountText = event.value.filter(Char::isDigit).take(MAX_AMOUNT_DIGITS).trimStart('0'), error = null)
            }
            SupplierDebtDetailUiEvent.OnFillAll -> {
                val remain = _uiState.value.detail?.debt?.remainAmount ?: return
                updatePay { it.copy(amountText = remain.toString(), error = null) }
            }
            is SupplierDebtDetailUiEvent.OnAccountSelected -> updatePay { it.copy(accountId = event.id, error = null) }
            is SupplierDebtDetailUiEvent.OnNoteChanged -> updatePay { it.copy(note = event.value.take(MAX_NOTE_LENGTH)) }
            SupplierDebtDetailUiEvent.OnReloadAccounts -> loadAccounts()
            SupplierDebtDetailUiEvent.OnPaySubmit -> requestConfirm()
            SupplierDebtDetailUiEvent.OnPayConfirm -> submit()
            SupplierDebtDetailUiEvent.OnPayConfirmDismiss -> updatePay { it.copy(confirming = false) }
        }
    }

    private fun updatePay(transform: (PayState) -> PayState) {
        _uiState.update { state ->
            val pay = state.pay ?: return@update state
            if (pay.isSubmitting) state else state.copy(pay = transform(pay))
        }
    }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            if (showSpinner) _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getDebt(debtId)) {
                is AppResult.Success ->
                    _uiState.update { it.copy(isLoading = false, detail = result.data, loadError = null) }
                is AppResult.Failure -> _uiState.update {
                    if (it.detail == null) it.copy(isLoading = false, loadError = result.error.displayMessage)
                    else it.copy(isLoading = false)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun openPay() {
        val debt = _uiState.value.detail?.debt ?: return
        if (!debt.canPay) return
        _uiState.update { it.copy(pay = PayState()) }
        loadAccounts()
    }

    private fun loadAccounts() {
        updatePay { it.copy(isLoadingAccounts = true, accountsError = null) }
        viewModelScope.launch {
            when (val result = getAccounts()) {
                is AppResult.Success -> updatePay { pay ->
                    // Máy chủ xếp tài khoản mặc định lên đầu: chọn sẵn tài khoản đầu tiên.
                    pay.copy(
                        isLoadingAccounts = false,
                        accounts = result.data,
                        accountId = pay.accountId?.takeIf { id -> result.data.any { it.id == id } }
                            ?: result.data.firstOrNull()?.id
                    )
                }
                is AppResult.Failure -> updatePay {
                    it.copy(isLoadingAccounts = false, accountsError = result.error.displayMessage)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun validate(): PayError? {
        val state = _uiState.value
        val debt = state.detail?.debt ?: return null
        val pay = state.pay ?: return null
        return when {
            pay.amount <= 0L -> PayError.AmountRequired
            pay.amount > debt.remainAmount -> PayError.AmountExceeds(debt.remainAmount)
            pay.accountId == null -> PayError.AccountRequired
            else -> null
        }
    }

    private fun requestConfirm() {
        val pay = _uiState.value.pay ?: return
        if (pay.isSubmitting) return
        val error = validate()
        updatePay { it.copy(error = error, confirming = error == null) }
    }

    private fun submit() {
        val state = _uiState.value
        val debt = state.detail?.debt ?: return
        val pay = state.pay ?: return
        if (pay.isSubmitting) return
        val accountId = pay.accountId
        val error = validate()
        if (error != null || accountId == null) {
            updatePay { it.copy(error = error, confirming = false) }
            return
        }

        val note = pay.note.trim()
        val key = Triple(pay.amount, accountId, note)
        val paymentId = if (pendingKey == key && pendingPaymentId != null) {
            checkNotNull(pendingPaymentId)
        } else {
            UuidV7.generate().also { pendingPaymentId = it; pendingKey = key }
        }

        _uiState.update { it.copy(pay = pay.copy(isSubmitting = true, confirming = false, error = null)) }
        viewModelScope.launch {
            val params = PayDebtParams(paymentId, debt.id, pay.amount, accountId, note.takeIf { it.isNotEmpty() })
            when (val result = payDebt(params)) {
                is AppResult.Success -> {
                    pendingPaymentId = null
                    pendingKey = null
                    _uiState.update { s ->
                        val current = s.detail
                        val payments = current?.payments.orEmpty().let { list ->
                            if (list.any { it.id == result.data.payment.id }) list else list + result.data.payment
                        }
                        s.copy(
                            pay = null,
                            detail = result.data.debt.let { d -> current?.copy(debt = d, payments = payments) }
                                ?: s.detail
                        )
                    }
                    _uiEffect.send(SupplierDebtDetailUiEffect.Paid)
                }
                is AppResult.Failure -> onPayFailure(result.error)
                AppResult.Loading -> Unit
            }
        }
    }

    private fun onPayFailure(error: AppError) {
        // Lỗi từ máy chủ nghĩa là đợt trả chưa được ghi nhận: lần sau dùng id mới.
        // Lỗi mạng thì giữ id: nếu máy chủ đã ghi nhận, gửi lại cùng nội dung sẽ không trừ tiền lần hai.
        if (error is AppError.Api) {
            pendingPaymentId = null
            pendingKey = null
        }
        _uiState.update { s ->
            s.copy(pay = s.pay?.copy(isSubmitting = false, error = PayError.Server(error.displayMessage)))
        }
        if (error.apiCode in REFRESH_CODES) load(showSpinner = false)
    }

    private companion object {
        /** Trạng thái khoản nợ đã đổi (đã trả đủ / đã hủy): tải lại để màn hình phản ánh đúng. */
        val REFRESH_CODES = setOf("DEBT_ALREADY_PAID", "STATE_CONFLICT")
    }
}
