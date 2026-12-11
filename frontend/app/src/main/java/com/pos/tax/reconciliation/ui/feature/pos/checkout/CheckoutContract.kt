package com.pos.tax.reconciliation.ui.feature.pos.checkout

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.domain.model.pos.BuyerRules
import com.pos.tax.reconciliation.domain.model.pos.CartEstimate
import com.pos.tax.reconciliation.domain.model.pos.PaymentDraft
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentPlanner

data class CheckoutUiState(
    val estimate: CartEstimate = CartEstimate(0, 0, 0, 0),
    val itemCount: Int = 0,
    val options: List<PaymentOption> = emptyList(),
    val isLoadingOptions: Boolean = true,
    val optionsError: String? = null,
    val drafts: List<PaymentDraft> = emptyList(),
    val note: String = "",
    val buyerEnabled: Boolean = false,
    val buyerTaxCode: String = "",
    val buyerName: String = "",
    val buyerAddress: String = "",
    val buyerEmail: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
) {
    val payable: Long get() = estimate.payable
    val remaining: Long get() = PaymentPlanner.remaining(payable, drafts)
    val isComplete: Boolean get() = PaymentPlanner.isComplete(payable, drafts)
    val willBePending: Boolean get() = PaymentPlanner.willBePending(drafts)
    val canSubmit: Boolean
        get() = isComplete && itemCount > 0 && !isSubmitting && !isLoadingOptions && buyerValid

    /** Company invoice: a valid tax code and a name are required; the address and email are optional. */
    val buyerTaxCodeInvalid: Boolean
        get() = buyerEnabled && buyerTaxCode.isNotBlank() && BuyerRules.normalizeTaxCode(buyerTaxCode) == null
    val buyerEmailInvalid: Boolean get() = buyerEnabled && !BuyerRules.isValidEmail(buyerEmail)
    val buyerValid: Boolean
        get() = !buyerEnabled || (BuyerRules.normalizeTaxCode(buyerTaxCode) != null &&
            buyerName.isNotBlank() && !buyerEmailInvalid)

    fun buyerParams(): BuyerParams? = if (!buyerEnabled) null else BuyerParams(
        type = "company", name = buyerName.trim(), taxCode = buyerTaxCode.trim(),
        address = buyerAddress.trim().takeIf { it.isNotEmpty() }, email = buyerEmail.trim().takeIf { it.isNotEmpty() }
    )

    /**
     * Phương thức có thể chọn: hợp của các tài khoản nhận tiền đang hoạt động. VietQR không hiện thành thẻ riêng:
     * nó cùng loại tài khoản và cùng quy tắc với chuyển khoản, nên chỉ giữ "Chuyển khoản" (BANK_TRANSFER).
     */
    val availableMethods: List<PaymentMethod>
        get() = PaymentMethod.entries.filter { m -> m != PaymentMethod.VIETQR && options.any { m in it.methods } }

    fun accountsFor(method: PaymentMethod): List<PaymentOption> = options.filter { method in it.methods }
}

sealed interface CheckoutUiEvent {
    data object OnRetryOptions : CheckoutUiEvent
    data object OnAddPayment : CheckoutUiEvent
    data class OnRemovePayment(val id: String) : CheckoutUiEvent
    data class OnMethodChanged(val id: String, val method: PaymentMethod) : CheckoutUiEvent
    data class OnAccountChanged(val id: String, val accountId: String) : CheckoutUiEvent
    data class OnAmountChanged(val id: String, val amount: Long) : CheckoutUiEvent
    /** Điền phần còn thiếu vào khoản này. */
    data class OnFillRemaining(val id: String) : CheckoutUiEvent
    data class OnTenderedChanged(val id: String, val tendered: Long?) : CheckoutUiEvent
    data class OnNoteChanged(val value: String) : CheckoutUiEvent
    data class OnBuyerToggled(val enabled: Boolean) : CheckoutUiEvent
    data class OnBuyerTaxCodeChanged(val value: String) : CheckoutUiEvent
    data class OnBuyerNameChanged(val value: String) : CheckoutUiEvent
    data class OnBuyerAddressChanged(val value: String) : CheckoutUiEvent
    data class OnBuyerEmailChanged(val value: String) : CheckoutUiEvent
    data object OnSubmit : CheckoutUiEvent
}

sealed interface CheckoutUiEffect {
    data class ShowMessage(val message: String) : CheckoutUiEffect
    data class ShowMessageRes(@StringRes val resId: Int) : CheckoutUiEffect
    /** Chốt đơn xong: mở hóa đơn (đã hoàn tất hoặc đang chờ chuyển khoản). */
    data class OpenInvoice(val invoiceId: String) : CheckoutUiEffect
    /** Giỏ trống (đã xóa ở nơi khác): quay lại. */
    data object Close : CheckoutUiEffect
}
