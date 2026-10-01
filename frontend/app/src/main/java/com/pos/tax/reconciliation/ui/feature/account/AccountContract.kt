package com.pos.tax.reconciliation.ui.feature.account

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.model.account.AccountType

data class AccountUiState(
    val currentUserRole: UserRole = UserRole.ADMIN,
    val summary: AccountSummary? = null,
    val accounts: List<Account> = emptyList(),
    val selectedTypeFilter: AccountType? = null,
    val selectedStatusFilter: AccountStatus = AccountStatus.ACTIVE,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,

    // Create / Edit Dialog State
    val showCreateEditDialog: Boolean = false,
    val editingAccountId: Long? = null,
    val formName: String = "",
    val formType: AccountType = AccountType.CASH,
    val formAccountNumber: String = "",
    val formBankName: String = "",
    val formBranch: String = "",
    val formAccountHolderName: String = "",
    val formInitialBalance: String = "",
    val formIsDefault: Boolean = false,
    val formDescription: String = "",
    val formNameError: String? = null,
    val formInitialBalanceError: String? = null,
    val isSubmittingForm: Boolean = false,

    // Adjust Balance Dialog State
    val showAdjustDialog: Boolean = false,
    val adjustingAccount: Account? = null,
    val adjustBalanceInput: String = "",
    val adjustReasonInput: String = "",
    val adjustBalanceError: String? = null,
    val adjustReasonError: String? = null,
    val isSubmittingAdjust: Boolean = false,

    // Close Account Dialog State
    val showCloseConfirmDialog: Boolean = false,
    val closingAccount: Account? = null,
    val isClosing: Boolean = false,

    // UI Enhancements State
    val isBalanceHidden: Boolean = false
) {
    val isEditing: Boolean get() = editingAccountId != null
}

sealed interface AccountUiEvent {
    data object OnRefresh : AccountUiEvent
    data object OnToggleBalanceVisibility : AccountUiEvent
    data class OnFilterTypeSelected(val type: AccountType?) : AccountUiEvent

    // Create / Edit Events
    data object OnOpenCreateDialog : AccountUiEvent
    data class OnOpenEditDialog(val account: Account) : AccountUiEvent
    data object OnDismissCreateEditDialog : AccountUiEvent
    data class OnFormNameChanged(val value: String) : AccountUiEvent
    data class OnFormTypeChanged(val type: AccountType) : AccountUiEvent
    data class OnFormAccountNumberChanged(val value: String) : AccountUiEvent
    data class OnFormBankNameChanged(val value: String) : AccountUiEvent
    data class OnFormBranchChanged(val value: String) : AccountUiEvent
    data class OnFormHolderNameChanged(val value: String) : AccountUiEvent
    data class OnFormInitialBalanceChanged(val value: String) : AccountUiEvent
    data class OnFormIsDefaultChanged(val value: Boolean) : AccountUiEvent
    data class OnFormDescriptionChanged(val value: String) : AccountUiEvent
    data object OnSubmitForm : AccountUiEvent

    // Adjust Balance Events
    data class OnOpenAdjustDialog(val account: Account) : AccountUiEvent
    data object OnDismissAdjustDialog : AccountUiEvent
    data class OnAdjustBalanceChanged(val value: String) : AccountUiEvent
    data class OnAdjustReasonChanged(val value: String) : AccountUiEvent
    data object OnSubmitAdjust : AccountUiEvent

    // Close Confirmation Events
    data class OnOpenCloseConfirmDialog(val account: Account) : AccountUiEvent
    data object OnDismissCloseConfirmDialog : AccountUiEvent
    data object OnConfirmCloseAccount : AccountUiEvent
}

sealed interface AccountUiEffect {
    data class ShowToast(val message: String) : AccountUiEffect
    data object NavigateBack : AccountUiEffect
}
