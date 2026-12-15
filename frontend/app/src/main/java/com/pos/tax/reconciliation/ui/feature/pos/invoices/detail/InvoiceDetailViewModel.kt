package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.displayMessage
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.bindTo
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.share.ReceiptFormat
import com.pos.tax.reconciliation.core.share.ReceiptSharer
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.PaymentDraft
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentPlanner
import com.pos.tax.reconciliation.domain.usecase.pos.AddPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.CancelPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.CancelPendingInvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.ConfirmPaymentUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetInvoiceUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetPaymentOptionsUseCase
import com.pos.tax.reconciliation.domain.usecase.pos.GetReceiptUseCase
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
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

/**
 * Chi tiết hóa đơn. Hóa đơn chờ chuyển khoản: hỏi lại máy chủ định kỳ khi màn đang hiện để thấy tiền về
 * (máy chủ xác nhận qua webhook hoặc người có quyền xác nhận thủ công).
 */
@HiltViewModel
class InvoiceDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val permissionChecker: PermissionChecker,
    private val getInvoice: GetInvoiceUseCase,
    private val getReceipt: GetReceiptUseCase,
    private val getPaymentOptions: GetPaymentOptionsUseCase,
    private val addPayment: AddPaymentUseCase,
    private val cancelPayment: CancelPaymentUseCase,
    private val confirmPayment: ConfirmPaymentUseCase,
    private val cancelPending: CancelPendingInvoiceUseCase,
    private val receiptSharer: ReceiptSharer
) : ViewModel() {

    private val invoiceId: String = checkNotNull(savedStateHandle[ARG_INVOICE_ID])

    private val readOnly: Boolean = savedStateHandle[ARG_READ_ONLY] ?: false

    private val _uiState = MutableStateFlow(
        InvoiceDetailUiState(canConfirmManual = permissionChecker.has(Permissions.PAYMENT_CONFIRM_MANUAL), readOnly = readOnly)
    )
    val uiState: StateFlow<InvoiceDetailUiState> = _uiState.asStateFlow()
    // Quyền nạp muộn sau am kill: cập nhật cờ khi PermissionChecker.loaded thay vì chụp một lần.
    init {
        permissionChecker.bindTo(viewModelScope, _uiState) { copy(canConfirmManual = permissionChecker.has(Permissions.PAYMENT_CONFIRM_MANUAL)) }
    }

    private val _uiEffect = Channel<InvoiceDetailUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var pollJob: Job? = null

    fun onEvent(event: InvoiceDetailUiEvent) {
        if (readOnly && event.changesInvoice()) return
        when (event) {
            InvoiceDetailUiEvent.OnScreenStarted -> {
                load(showSpinner = _uiState.value.invoice == null)
                startPolling()
            }
            InvoiceDetailUiEvent.OnScreenStopped -> pollJob?.cancel()
            InvoiceDetailUiEvent.OnRefresh -> load(showSpinner = true)
            is InvoiceDetailUiEvent.OnConfirmPaymentClick -> setDialog(InvoiceDialog.ConfirmPayment(event.paymentId))
            is InvoiceDetailUiEvent.OnCancelPaymentClick -> setDialog(InvoiceDialog.CancelPayment(event.paymentId))
            InvoiceDetailUiEvent.OnCancelPendingClick -> setDialog(InvoiceDialog.CancelPending)
            InvoiceDetailUiEvent.OnAddPaymentClick -> openAddPayment()
            InvoiceDetailUiEvent.OnDialogDismiss -> if (!_uiState.value.isActing) setDialog(InvoiceDialog.None)
            is InvoiceDetailUiEvent.OnConfirmPayment ->
                act { confirmPayment(invoiceId, event.paymentId, event.note.trim().takeIf { it.isNotEmpty() }) }
            is InvoiceDetailUiEvent.OnCancelPayment -> act { cancelPayment(invoiceId, event.paymentId) }
            is InvoiceDetailUiEvent.OnCancelPending -> act { cancelPending(invoiceId, event.reason.trim()) }

            is InvoiceDetailUiEvent.OnAddMethodChanged -> updateAddDraft { d ->
                val account = addAccounts(event.method).firstOrNull()?.id
                d.copy(method = event.method, accountId = account, tenderedAmount = null)
            }
            is InvoiceDetailUiEvent.OnAddAccountChanged -> updateAddDraft { it.copy(accountId = event.accountId) }
            is InvoiceDetailUiEvent.OnAddAmountChanged -> updateAddDraft {
                it.copy(amount = event.amount, tenderedAmount = it.tenderedAmount?.takeIf { t -> t >= event.amount })
            }
            InvoiceDetailUiEvent.OnAddFillRemaining -> updateAddDraft {
                it.copy(amount = _uiState.value.invoice?.remainingAmount ?: it.amount, tenderedAmount = null)
            }
            is InvoiceDetailUiEvent.OnAddTenderedChanged -> updateAddDraft { it.copy(tenderedAmount = event.tendered) }
            InvoiceDetailUiEvent.OnAddPaymentSubmit -> submitAddPayment()

            is InvoiceDetailUiEvent.OnShareReceipt -> shareReceipt(event.format)
        }
    }

    private fun setDialog(dialog: InvoiceDialog) = _uiState.update { it.copy(dialog = dialog) }

    private fun load(showSpinner: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showSpinner, loadError = null) }
            when (val result = getInvoice(invoiceId)) {
                is AppResult.Success -> _uiState.update { it.copy(isLoading = false, invoice = result.data) }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.displayMessage) }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Chỉ hỏi khi còn chờ thanh toán; lỗi mạng tạm thời thì bỏ qua và hỏi lại vòng sau. */
    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                val current = _uiState.value
                if (current.invoice?.status != InvoiceStatus.PENDING_PAYMENT || current.isActing) continue
                val result = getInvoice(invoiceId)
                if (result is AppResult.Success) {
                    val before = current.invoice
                    _uiState.update { s -> if (s.isActing) s else s.copy(invoice = result.data) }
                    if (before?.status == InvoiceStatus.PENDING_PAYMENT && result.data.status != before.status) {
                        notifyStatusChange(result.data)
                    }
                }
            }
        }
    }

    private fun notifyStatusChange(invoice: Invoice) {
        val effect = when (invoice.status) {
            // Webhook confirmed more than the payment asked for: say so instead of "đã nhận đủ tiền"
            InvoiceStatus.COMPLETED -> if (invoice.summary.hasOverpaid) {
                InvoiceDetailUiEffect.ShowMessageRes(
                    R.string.pos_detail_now_completed_overpaid, listOf(CurrencyFormatter.formatVnd(invoice.summary.overpaidAmount))
                )
            } else {
                InvoiceDetailUiEffect.ShowMessageRes(R.string.pos_detail_now_completed)
            }
            InvoiceStatus.CANCELLED -> InvoiceDetailUiEffect.ShowMessageRes(R.string.pos_detail_now_cancelled)
            InvoiceStatus.PENDING_PAYMENT -> return
        }
        _uiEffect.trySend(effect)
    }

    /** Chạy một thao tác thay đổi hóa đơn rồi cập nhật theo hóa đơn máy chủ trả về. */
    private fun act(block: suspend () -> AppResult<Invoice>) {
        if (_uiState.value.isActing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isActing = true) }
            when (val result = block()) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isActing = false, invoice = result.data, dialog = InvoiceDialog.None)
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isActing = false) }
                    _uiEffect.send(InvoiceDetailUiEffect.ShowMessage(result.error.displayMessage))
                    // Trạng thái có thể đã đổi (ví dụ webhook vừa xác nhận): lấy lại bản mới nhất.
                    load(showSpinner = false)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    // ---- Thêm khoản thanh toán

    private fun openAddPayment() {
        val remaining = _uiState.value.invoice?.remainingAmount ?: return
        setDialog(InvoiceDialog.AddPayment(draft = null, options = emptyList(), isLoading = true))
        viewModelScope.launch {
            when (val result = getPaymentOptions()) {
                is AppResult.Success -> {
                    val options = result.data
                    val method = PaymentMethod.entries.firstOrNull { m -> options.any { m in it.methods } } ?: PaymentMethod.CASH
                    val account = options.firstOrNull { method in it.methods }?.id
                    val draft = PaymentDraft(UuidV7.generate(), method, account, remaining)
                    _uiState.update { s ->
                        if (s.dialog is InvoiceDialog.AddPayment) s.copy(dialog = InvoiceDialog.AddPayment(draft, options, false)) else s
                    }
                }
                is AppResult.Failure -> {
                    setDialog(InvoiceDialog.None)
                    _uiEffect.send(InvoiceDetailUiEffect.ShowMessage(result.error.displayMessage))
                }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun addAccounts(method: PaymentMethod) = _uiState.value.addPaymentAccounts(method)

    private fun updateAddDraft(transform: (PaymentDraft) -> PaymentDraft) {
        _uiState.update { s ->
            val dialog = s.dialog as? InvoiceDialog.AddPayment ?: return@update s
            val draft = dialog.draft ?: return@update s
            s.copy(dialog = dialog.copy(draft = transform(draft)))
        }
    }

    /** Mã khoản giữ nguyên khi bấm lại (gửi lại không tạo trùng); chỉ đổi khi người dùng mở form mới. */
    private fun submitAddPayment() {
        val state = _uiState.value
        val draft = state.addPaymentDraft ?: return
        if (!state.canSubmitAddPayment()) return
        val params = PaymentPlanner.toParams(listOf(draft)).first()
        act { addPayment(invoiceId, params) }
    }

    // ---- Biên lai

    private fun shareReceipt(format: ReceiptFormat) {
        if (_uiState.value.isPreparingReceipt) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingReceipt = true) }
            when (val result = getReceipt(invoiceId)) {
                is AppResult.Success -> {
                    val file = runCatching { receiptSharer.create(result.data, format) }.getOrNull()
                    if (file != null) {
                        _uiEffect.send(InvoiceDetailUiEffect.ShareReceipt(receiptSharer.chooser(file, null)))
                    } else {
                        _uiEffect.send(InvoiceDetailUiEffect.ShowMessageRes(R.string.pos_receipt_failed))
                    }
                }
                is AppResult.Failure -> _uiEffect.send(InvoiceDetailUiEffect.ShowMessage(result.error.displayMessage))
                AppResult.Loading -> Unit
            }
            _uiState.update { it.copy(isPreparingReceipt = false) }
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 4_000L
    }
}
