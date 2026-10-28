package com.pos.tax.reconciliation.ui.feature.returns.create

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice

data class ReturnCreateUiState(
    val invoiceCode: String = "",
    val invoice: ReturnableInvoice? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val drafts: List<ReturnLineDraft> = emptyList(),
    val refundMethod: RefundMethod = RefundMethod.CASH,
    val accounts: List<PaymentOption> = emptyList(),
    val accountId: String? = null,
    val reason: String = "",
    val isSubmitting: Boolean = false,
    @StringRes val formErrorRes: Int? = null,
    val serverError: String? = null
) {
    val fullReturnRequired: Boolean get() = invoice?.fullReturnRequired == true
    val hasPendingReturn: Boolean get() = invoice?.hasPendingReturn == true

    /** Tài khoản hợp lệ cho hình thức hoàn tiền đang chọn. */
    val visibleAccounts: List<PaymentOption>
        get() = accounts.filter { refundMethod.acceptsAccountType(it.accountType) }

    val selectedDrafts: List<ReturnLineDraft> get() = drafts.filter { it.selected }
    val estimateTotal: Long get() = selectedDrafts.sumOf { it.estimateAmount }

    val canSubmit: Boolean
        get() = invoice != null &&
            !hasPendingReturn &&
            !isSubmitting &&
            selectedDrafts.isNotEmpty() &&
            selectedDrafts.all { it.isValid } &&
            visibleAccounts.any { it.id == accountId }
}
