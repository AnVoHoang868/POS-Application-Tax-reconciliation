package com.pos.tax.reconciliation.ui.feature.supplier_debts.detail

import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail

/** Lỗi nhập ở bảng trả nợ; màn hình đổi sang chuỗi hiển thị để ViewModel không phụ thuộc tài nguyên. */
sealed interface PayError {
    data object AmountRequired : PayError
    data class AmountExceeds(val remain: Long) : PayError
    data object AccountRequired : PayError
    data class Server(val message: String) : PayError
}

data class PayState(
    val accounts: List<DebtPayAccount> = emptyList(),
    val isLoadingAccounts: Boolean = true,
    val accountsError: String? = null,
    val amountText: String = "",
    val accountId: String? = null,
    val note: String = "",
    val error: PayError? = null,
    /** Đang hỏi xác nhận trước khi ghi nhận khoản trả (không hoàn tác được). */
    val confirming: Boolean = false,
    val isSubmitting: Boolean = false
) {
    val amount: Long get() = amountText.toLongOrNull() ?: 0L

    /** Nút xác nhận chỉ bật khi dữ liệu đã hợp lệ (UIRule 3.2). */
    fun canSubmit(remain: Long): Boolean =
        amount in 1..remain && accountId != null && accounts.isNotEmpty() && !isLoadingAccounts && !isSubmitting

    fun selectedAccount(): DebtPayAccount? = accounts.firstOrNull { it.id == accountId }
}

data class SupplierDebtDetailUiState(
    val detail: SupplierDebtDetail? = null,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    /** null: bảng trả nợ đang đóng. */
    val pay: PayState? = null
)

sealed interface SupplierDebtDetailUiEvent {
    data object OnScreenResumed : SupplierDebtDetailUiEvent
    data object OnRetry : SupplierDebtDetailUiEvent
    data object OnPayClick : SupplierDebtDetailUiEvent
    data object OnPayDismiss : SupplierDebtDetailUiEvent
    data class OnAmountChanged(val value: String) : SupplierDebtDetailUiEvent
    data object OnFillAll : SupplierDebtDetailUiEvent
    data class OnAccountSelected(val id: String) : SupplierDebtDetailUiEvent
    data class OnNoteChanged(val value: String) : SupplierDebtDetailUiEvent
    data object OnReloadAccounts : SupplierDebtDetailUiEvent
    /** Bấm nút ở bảng trả nợ: kiểm tra rồi hỏi xác nhận. */
    data object OnPaySubmit : SupplierDebtDetailUiEvent
    data object OnPayConfirm : SupplierDebtDetailUiEvent
    data object OnPayConfirmDismiss : SupplierDebtDetailUiEvent
}

sealed interface SupplierDebtDetailUiEffect {
    data object Paid : SupplierDebtDetailUiEffect
}
