package com.pos.tax.reconciliation.ui.feature.account

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType

data class AccountUiState(
    /** account.manage: tạo, sửa, kiểm kê, đóng. */
    val canManage: Boolean = false,
    /** cashbook.write: chuyển quỹ. */
    val canTransfer: Boolean = false,
    /** Có ít nhất một trong hai cờ trên thì được xem. */
    val canView: Boolean = false,
    val summary: AccountSummary? = null,
    val accounts: List<Account> = emptyList(),
    val selectedTypeFilter: AccountType? = null,
    val selectedStatusFilter: AccountStatus = AccountStatus.ACTIVE,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,

    // Tạo / sửa
    val showCreateEditDialog: Boolean = false,
    val editingAccountId: String? = null,
    val formName: String = "",
    val formType: AccountType = AccountType.CASH,
    val formBankCode: String = "",
    val formAccountNumber: String = "",
    val formBankName: String = "",
    val formBranch: String = "",
    val formAccountHolderName: String = "",
    val formInitialBalance: String = "",
    val formIsDefault: Boolean = false,
    val formNameError: String? = null,
    val formBankError: String? = null,
    val formInitialBalanceError: String? = null,
    val isSubmittingForm: Boolean = false,

    // Kiểm kê / điều chỉnh
    val showAdjustDialog: Boolean = false,
    val adjustingAccount: Account? = null,
    val adjustRequestId: String = "",
    val adjustBalanceInput: String = "",
    val adjustReasonInput: String = "",
    val adjustBalanceError: String? = null,
    val adjustReasonError: String? = null,
    val isSubmittingAdjust: Boolean = false,

    // Chuyển quỹ
    val showTransferDialog: Boolean = false,
    val transferFrom: Account? = null,
    val transferToId: String? = null,
    val transferRequestId: String = "",
    val transferAmountInput: String = "",
    val transferNoteInput: String = "",
    val transferAmountError: String? = null,
    val transferToError: String? = null,
    val isSubmittingTransfer: Boolean = false,

    // Đóng
    val showCloseConfirmDialog: Boolean = false,
    val closingAccount: Account? = null,
    val isClosing: Boolean = false,

    val isBalanceHidden: Boolean = false
) {
    val isEditing: Boolean get() = editingAccountId != null

    /** Tài khoản đang hoạt động khác tài khoản nguồn, dùng làm danh sách đích khi chuyển quỹ. */
    val transferTargets: List<Account>
        get() = (summary?.accounts ?: accounts)
            .filter { it.status == AccountStatus.ACTIVE && it.id != transferFrom?.id }
}

sealed interface AccountUiEvent {
    data object OnRefresh : AccountUiEvent
    data object OnToggleBalanceVisibility : AccountUiEvent
    data class OnFilterTypeSelected(val type: AccountType?) : AccountUiEvent

    data object OnOpenCreateDialog : AccountUiEvent
    data class OnOpenEditDialog(val account: Account) : AccountUiEvent
    data object OnDismissCreateEditDialog : AccountUiEvent
    data class OnFormNameChanged(val value: String) : AccountUiEvent
    data class OnFormTypeChanged(val type: AccountType) : AccountUiEvent
    data class OnFormBankCodeChanged(val value: String) : AccountUiEvent
    data class OnFormAccountNumberChanged(val value: String) : AccountUiEvent
    data class OnFormBankNameChanged(val value: String) : AccountUiEvent
    data class OnFormBranchChanged(val value: String) : AccountUiEvent
    data class OnFormHolderNameChanged(val value: String) : AccountUiEvent
    data class OnFormInitialBalanceChanged(val value: String) : AccountUiEvent
    data class OnFormIsDefaultChanged(val value: Boolean) : AccountUiEvent
    data object OnSubmitForm : AccountUiEvent

    data class OnOpenAdjustDialog(val account: Account) : AccountUiEvent
    data object OnDismissAdjustDialog : AccountUiEvent
    data class OnAdjustBalanceChanged(val value: String) : AccountUiEvent
    data class OnAdjustReasonChanged(val value: String) : AccountUiEvent
    data object OnSubmitAdjust : AccountUiEvent

    data class OnOpenTransferDialog(val account: Account) : AccountUiEvent
    data object OnDismissTransferDialog : AccountUiEvent
    data class OnTransferToSelected(val accountId: String) : AccountUiEvent
    data class OnTransferAmountChanged(val value: String) : AccountUiEvent
    data class OnTransferNoteChanged(val value: String) : AccountUiEvent
    data object OnSubmitTransfer : AccountUiEvent

    data class OnOpenCloseConfirmDialog(val account: Account) : AccountUiEvent
    data object OnDismissCloseConfirmDialog : AccountUiEvent
    data object OnConfirmCloseAccount : AccountUiEvent
}

sealed interface AccountUiEffect {
    data class ShowToast(val message: String) : AccountUiEffect
    data object NavigateBack : AccountUiEffect
}
