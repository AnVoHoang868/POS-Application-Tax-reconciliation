package com.pos.tax.reconciliation.ui.feature.cashbook.detail

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.domain.model.cashbook.Expense

/** Hộp hủy phiếu (M9-S4), nằm trong màn chi tiết. */
data class VoidDialogState(
    val reason: String = "",
    @StringRes val reasonError: Int? = null,
    /** Lỗi cấp hộp (thiếu số dư, tài khoản đã đóng, mạng...): luôn hiện TRONG hộp, không bằng Snackbar. */
    @StringRes val errorRes: Int? = null,
    val isVoiding: Boolean = false,
    /** Sau ACCOUNT_CLOSED hoặc STATE_CONFLICT không thể thành công khi thử lại: nút Hủy phiếu mờ. */
    val blocked: Boolean = false,
    /** Sau lỗi mạng: nút xác nhận đổi thành "Thử lại". */
    val networkError: Boolean = false
) {
    val reasonValid: Boolean get() = reason.trim().isNotEmpty()
}

data class ExpenseDetailUiState(
    val expense: Expense? = null,
    val isLoading: Boolean = true,
    @StringRes val loadErrorRes: Int? = null,
    val notFound: Boolean = false,
    val noPermission: Boolean = false,
    /** Có cờ account.manage (chỉ ADMIN); không có thì không dựng nút Hủy phiếu. */
    val canVoidPermission: Boolean = false,
    val voidDialog: VoidDialogState? = null,
    val isReadOnly: Boolean = false,
    val isOnline: Boolean = true
) {
    /** Dựng nút "Hủy phiếu": đúng quyền và phiếu còn hiệu lực. */
    val showVoidButton: Boolean get() = canVoidPermission && expense != null && !expense.isVoided

    /** Nút hủy bấm được: gói còn hiệu lực và có mạng. */
    val voidEnabled: Boolean get() = showVoidButton && !isReadOnly && isOnline

    @get:StringRes
    val voidHelper: Int?
        get() = when {
            !showVoidButton -> null
            isReadOnly -> com.pos.tax.reconciliation.R.string.m9_detail_helper_void_readonly
            !isOnline -> com.pos.tax.reconciliation.R.string.m9_detail_helper_void_offline
            else -> null
        }
}

sealed interface ExpenseDetailUiEvent {
    data object OnRetry : ExpenseDetailUiEvent
    data object OnVoidClicked : ExpenseDetailUiEvent
    data class OnVoidReasonChanged(val raw: String) : ExpenseDetailUiEvent
    data object OnVoidConfirm : ExpenseDetailUiEvent
    data object OnVoidDismiss : ExpenseDetailUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ExpenseDetailUiEvent
}

sealed interface ExpenseDetailUiEffect {
    data class ShowVoided(val code: String) : ExpenseDetailUiEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ExpenseDetailUiEffect
}
