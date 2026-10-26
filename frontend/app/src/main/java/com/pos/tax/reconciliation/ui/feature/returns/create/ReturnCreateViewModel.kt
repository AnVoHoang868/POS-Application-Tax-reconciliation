package com.pos.tax.reconciliation.ui.feature.returns.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.core.util.toDisplayString
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.returns.CreateReturnParams
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnLineParams
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.CreateReturnUseCase
import com.pos.tax.reconciliation.domain.usecase.returns.LookupReturnableInvoicesUseCase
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

/**
 * Lập phiếu trả cho một hóa đơn. Id phiếu (UUIDv7) sinh một lần và giữ trong SavedStateHandle để bấm lại
 * hoặc xoay màn hình không tạo phiếu trùng; chỉ đổi khi người dùng sửa nội dung sau lần gửi đầu.
 */
@HiltViewModel
class ReturnCreateViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val lookup: LookupReturnableInvoicesUseCase,
    private val getAccounts: GetAccountsUseCase,
    private val createReturn: CreateReturnUseCase
) : ViewModel() {

    private val invoiceId: String = checkNotNull(savedStateHandle[ARG_INVOICE_ID])
    private val invoiceCode: String = savedStateHandle.get<String>(ARG_INVOICE_CODE).orEmpty()

    private val _uiState = MutableStateFlow(ReturnCreateUiState(invoiceCode = invoiceCode))
    val uiState: StateFlow<ReturnCreateUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<ReturnCreateUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private val requestId: String
        get() = savedStateHandle.get<String>(KEY_REQUEST_ID)
            ?: UuidV7.generate().also { savedStateHandle[KEY_REQUEST_ID] = it }

    private var submitted = false

    init {
        load()
    }

    fun onEvent(event: ReturnCreateUiEvent) {
        when (event) {
            ReturnCreateUiEvent.OnRetry -> load()
            is ReturnCreateUiEvent.OnToggleLine -> updateDraft(event.invoiceDetailId) {
                if (_uiState.value.fullReturnRequired) it else it.copy(selected = !it.selected)
            }
            is ReturnCreateUiEvent.OnQuantityChanged -> updateDraft(event.invoiceDetailId) {
                if (_uiState.value.fullReturnRequired) it else it.copy(quantityInput = sanitizeQuantity(event.value))
            }
            is ReturnCreateUiEvent.OnRestockChanged -> updateDraft(event.invoiceDetailId) {
                it.copy(restock = event.restock)
            }
            is ReturnCreateUiEvent.OnLineReasonChanged -> updateDraft(event.invoiceDetailId) {
                it.copy(reason = event.value.take(MAX_REASON_LENGTH))
            }
            is ReturnCreateUiEvent.OnMethodSelected -> {
                onInputChanged()
                _uiState.update { it.withMethod(event.method) }
            }
            is ReturnCreateUiEvent.OnAccountSelected -> {
                onInputChanged()
                _uiState.update { it.copy(accountId = event.accountId, formErrorRes = null, serverError = null) }
            }
            is ReturnCreateUiEvent.OnReasonChanged -> {
                onInputChanged()
                _uiState.update { it.copy(reason = event.value.take(MAX_REASON_LENGTH)) }
            }
            ReturnCreateUiEvent.OnSubmit -> submit()
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            val query = invoiceCode.ifBlank { invoiceId }
            when (val result = lookup(query)) {
                is AppResult.Success -> {
                    val invoice = result.data.firstOrNull { it.invoiceId == invoiceId }
                    val accounts = loadAccounts()
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            invoice = invoice,
                            drafts = invoice?.let(::buildDrafts).orEmpty(),
                            accounts = accounts
                        ).withMethod(state.refundMethod)
                    }
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, loadError = result.error.displayMessage)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun loadAccounts(): List<Account> =
        when (val result = getAccounts(accountType = null, status = AccountStatus.ACTIVE)) {
            is AppResult.Success -> result.data
            is AppResult.Failure -> {
                _uiEffect.send(ReturnCreateUiEffect.ShowMessage(result.error.displayMessage))
                emptyList()
            }
            AppResult.Loading -> emptyList()
        }

    private fun buildDrafts(invoice: ReturnableInvoice): List<ReturnLineDraft> =
        invoice.lines.filter { it.isSelectable }.map { line ->
            ReturnLineDraft(
                line = line,
                children = invoice.lines.filter { it.parentId == line.invoiceDetailId },
                // Hóa đơn có voucher: chọn sẵn và khóa toàn bộ dòng, số lượng là mức còn trả được.
                selected = invoice.fullReturnRequired,
                quantityInput = line.returnableQuantity.toDisplayString()
            )
        }

    private fun updateDraft(invoiceDetailId: String, transform: (ReturnLineDraft) -> ReturnLineDraft) {
        onInputChanged()
        _uiState.update { state ->
            state.copy(
                drafts = state.drafts.map { if (it.line.invoiceDetailId == invoiceDetailId) transform(it) else it },
                formErrorRes = null,
                serverError = null
            )
        }
    }

    /** Sau lần gửi đầu, mọi chỉnh sửa tạo ra yêu cầu khác nên cần id mới. */
    private fun onInputChanged() {
        if (submitted) {
            savedStateHandle[KEY_REQUEST_ID] = UuidV7.generate()
            submitted = false
        }
    }

    private fun sanitizeQuantity(raw: String): String {
        val normalized = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
        val firstDot = normalized.indexOf('.')
        val single = if (firstDot < 0) normalized else {
            normalized.substring(0, firstDot + 1) + normalized.substring(firstDot + 1).replace(".", "")
        }
        return single.take(MAX_QUANTITY_LENGTH)
    }

    private fun submit() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val invoice = state.invoice ?: return
        if (state.selectedDrafts.isEmpty()) {
            _uiState.update { it.copy(formErrorRes = R.string.returns_err_no_line) }
            return
        }
        if (!state.selectedDrafts.all { it.isValid }) return
        val accountId = state.accountId?.takeIf { id -> state.visibleAccounts.any { it.id == id } }
        if (accountId == null) {
            _uiState.update { it.copy(formErrorRes = R.string.returns_err_no_account) }
            return
        }
        val params = CreateReturnParams(
            id = requestId,
            invoiceId = invoice.invoiceId,
            lines = state.selectedDrafts.map {
                ReturnLineParams(
                    invoiceDetailId = it.line.invoiceDetailId,
                    quantity = it.quantity,
                    serial = it.line.serial,
                    restock = it.restock,
                    reason = it.reason.trim().ifEmpty { null }
                )
            },
            refundMethod = state.refundMethod,
            accountId = accountId,
            reason = state.reason.trim().ifEmpty { null }
        )
        submitted = true
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, formErrorRes = null, serverError = null) }
            when (val result = createReturn(params)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false) }
                    _uiEffect.send(ReturnCreateUiEffect.Created(result.data.id))
                }
                is AppResult.Failure -> {
                    val res = result.error.returnErrorRes()
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            formErrorRes = res,
                            serverError = if (res == null) result.error.displayMessage else null
                        )
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Đổi hình thức: giữ tài khoản cũ nếu còn hợp lệ, không thì chọn tài khoản mặc định hoặc tài khoản đầu tiên. */
    private fun ReturnCreateUiState.withMethod(method: RefundMethod): ReturnCreateUiState {
        val next = copy(refundMethod = method, formErrorRes = null, serverError = null)
        val valid = next.visibleAccounts
        val chosen = valid.firstOrNull { it.id == accountId } ?: valid.firstOrNull { it.isDefault } ?: valid.firstOrNull()
        return next.copy(accountId = chosen?.id)
    }

    private companion object {
        const val KEY_REQUEST_ID = "returnRequestId"
        const val MAX_REASON_LENGTH = 200
        const val MAX_QUANTITY_LENGTH = 12
    }
}
