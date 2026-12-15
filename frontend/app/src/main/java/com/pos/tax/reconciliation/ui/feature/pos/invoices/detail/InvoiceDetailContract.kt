package com.pos.tax.reconciliation.ui.feature.pos.invoices.detail

import android.content.Intent
import com.pos.tax.reconciliation.core.share.ReceiptFormat
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.PaymentDraft
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentPlanner

const val ARG_INVOICE_ID = "invoiceId"

/** `true`: view only (opened from the reports); every button that changes the invoice or shares it is hidden and ignored. */
const val ARG_READ_ONLY = "readOnly"

/** Hộp thoại/bảng đang mở trên màn chi tiết hóa đơn. */
sealed interface InvoiceDialog {
    data object None : InvoiceDialog
    data class ConfirmPayment(val paymentId: String) : InvoiceDialog
    data class CancelPayment(val paymentId: String) : InvoiceDialog
    data object CancelPending : InvoiceDialog
    /** Thêm khoản cho phần còn thiếu của hóa đơn đang chờ. */
    data class AddPayment(val draft: PaymentDraft?, val options: List<PaymentOption>, val isLoading: Boolean) : InvoiceDialog
}

data class InvoiceDetailUiState(
    val invoice: Invoice? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    /** Đang gọi thao tác (xác nhận, hủy, thêm khoản...). */
    val isActing: Boolean = false,
    val canConfirmManual: Boolean = false,
    val dialog: InvoiceDialog = InvoiceDialog.None,
    val isPreparingReceipt: Boolean = false,
    /** View only: no action bar, no pending-transfer actions. */
    val readOnly: Boolean = false
) {
    val addPaymentDraft: PaymentDraft? get() = (dialog as? InvoiceDialog.AddPayment)?.draft

    fun canSubmitAddPayment(): Boolean {
        val inv = invoice ?: return false
        val draft = addPaymentDraft ?: return false
        return !isActing && PaymentPlanner.isComplete(inv.remainingAmount, listOf(draft))
    }

    val addPaymentMethods: List<PaymentMethod>
        get() = (dialog as? InvoiceDialog.AddPayment)?.options.orEmpty().let { options ->
            PaymentMethod.entries.filter { m -> options.any { m in it.methods } }
        }

    fun addPaymentAccounts(method: PaymentMethod): List<PaymentOption> =
        (dialog as? InvoiceDialog.AddPayment)?.options.orEmpty().filter { method in it.methods }
}

sealed interface InvoiceDetailUiEvent {
    /** Màn hiện lên: tải và (nếu đang chờ) bắt đầu hỏi lại trạng thái định kỳ. */
    data object OnScreenStarted : InvoiceDetailUiEvent
    data object OnScreenStopped : InvoiceDetailUiEvent
    data object OnRefresh : InvoiceDetailUiEvent
    data class OnConfirmPaymentClick(val paymentId: String) : InvoiceDetailUiEvent
    data class OnCancelPaymentClick(val paymentId: String) : InvoiceDetailUiEvent
    data object OnCancelPendingClick : InvoiceDetailUiEvent
    data object OnAddPaymentClick : InvoiceDetailUiEvent
    data object OnDialogDismiss : InvoiceDetailUiEvent
    data class OnConfirmPayment(val paymentId: String, val note: String) : InvoiceDetailUiEvent
    data class OnCancelPayment(val paymentId: String) : InvoiceDetailUiEvent
    data class OnCancelPending(val reason: String) : InvoiceDetailUiEvent

    // Form thêm khoản thanh toán
    data class OnAddMethodChanged(val method: PaymentMethod) : InvoiceDetailUiEvent
    data class OnAddAccountChanged(val accountId: String) : InvoiceDetailUiEvent
    data class OnAddAmountChanged(val amount: Long) : InvoiceDetailUiEvent
    data object OnAddFillRemaining : InvoiceDetailUiEvent
    data class OnAddTenderedChanged(val tendered: Long?) : InvoiceDetailUiEvent
    data object OnAddPaymentSubmit : InvoiceDetailUiEvent

    data class OnShareReceipt(val format: ReceiptFormat) : InvoiceDetailUiEvent
}

/** Everything except loading and closing a dialog changes the invoice or shares its receipt, so a read-only view ignores it. */
fun InvoiceDetailUiEvent.changesInvoice(): Boolean = when (this) {
    InvoiceDetailUiEvent.OnScreenStarted, InvoiceDetailUiEvent.OnScreenStopped,
    InvoiceDetailUiEvent.OnRefresh, InvoiceDetailUiEvent.OnDialogDismiss -> false
    else -> true
}

sealed interface InvoiceDetailUiEffect {
    data class ShowMessage(val message: String) : InvoiceDetailUiEffect
    data class ShowMessageRes(val resId: Int, val args: List<Any> = emptyList()) : InvoiceDetailUiEffect
    data class ShareReceipt(val chooser: Intent) : InvoiceDetailUiEffect
}
