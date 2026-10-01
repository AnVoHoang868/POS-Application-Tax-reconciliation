package com.pos.tax.reconciliation.ui.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.usecase.account.AdjustAccountBalanceUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CloseAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CreateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.UpdateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val getAccountsUseCase: GetAccountsUseCase,
    private val getAccountSummaryUseCase: GetAccountSummaryUseCase,
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountUseCase: UpdateAccountUseCase,
    private val adjustAccountBalanceUseCase: AdjustAccountBalanceUseCase,
    private val closeAccountUseCase: CloseAccountUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<AccountUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadData()
    }

    fun onEvent(event: AccountUiEvent) {
        when (event) {
            AccountUiEvent.OnRefresh -> loadData(isRefresh = true)
            AccountUiEvent.OnToggleBalanceVisibility -> _uiState.update { it.copy(isBalanceHidden = !it.isBalanceHidden) }
            is AccountUiEvent.OnFilterTypeSelected -> {
                _uiState.update { it.copy(selectedTypeFilter = event.type) }
                loadAccounts()
            }
            AccountUiEvent.OnOpenCreateDialog -> resetAndOpenCreateDialog()
            is AccountUiEvent.OnOpenEditDialog -> populateAndOpenEditDialog(event.account)
            AccountUiEvent.OnDismissCreateEditDialog -> _uiState.update {
                it.copy(showCreateEditDialog = false, formNameError = null, formInitialBalanceError = null)
            }
            is AccountUiEvent.OnFormNameChanged -> _uiState.update { it.copy(formName = event.value, formNameError = null) }
            is AccountUiEvent.OnFormTypeChanged -> _uiState.update { it.copy(formType = event.type) }
            is AccountUiEvent.OnFormAccountNumberChanged -> _uiState.update { it.copy(formAccountNumber = event.value) }
            is AccountUiEvent.OnFormBankNameChanged -> _uiState.update { it.copy(formBankName = event.value) }
            is AccountUiEvent.OnFormBranchChanged -> _uiState.update { it.copy(formBranch = event.value) }
            is AccountUiEvent.OnFormHolderNameChanged -> _uiState.update { it.copy(formAccountHolderName = event.value) }
            is AccountUiEvent.OnFormInitialBalanceChanged -> _uiState.update { it.copy(formInitialBalance = event.value, formInitialBalanceError = null) }
            is AccountUiEvent.OnFormIsDefaultChanged -> _uiState.update { it.copy(formIsDefault = event.value) }
            is AccountUiEvent.OnFormDescriptionChanged -> _uiState.update { it.copy(formDescription = event.value) }
            AccountUiEvent.OnSubmitForm -> submitForm()

            is AccountUiEvent.OnOpenAdjustDialog -> populateAndOpenAdjustDialog(event.account)
            AccountUiEvent.OnDismissAdjustDialog -> _uiState.update {
                it.copy(showAdjustDialog = false, adjustBalanceError = null, adjustReasonError = null)
            }
            is AccountUiEvent.OnAdjustBalanceChanged -> _uiState.update { it.copy(adjustBalanceInput = event.value, adjustBalanceError = null) }
            is AccountUiEvent.OnAdjustReasonChanged -> _uiState.update { it.copy(adjustReasonInput = event.value, adjustReasonError = null) }
            AccountUiEvent.OnSubmitAdjust -> submitAdjust()

            is AccountUiEvent.OnOpenCloseConfirmDialog -> _uiState.update {
                it.copy(showCloseConfirmDialog = true, closingAccount = event.account)
            }
            AccountUiEvent.OnDismissCloseConfirmDialog -> _uiState.update {
                it.copy(showCloseConfirmDialog = false, closingAccount = null)
            }
            AccountUiEvent.OnConfirmCloseAccount -> confirmCloseAccount()
        }
    }

    private fun loadData(isRefresh: Boolean = false) {
        viewModelScope.launch {
            if (isRefresh) {
                _uiState.update { it.copy(isRefreshing = true) }
            } else {
                _uiState.update { it.copy(isLoading = true) }
            }

            // Load user profile for role checks
            getCurrentUserUseCase().onSuccess { profile ->
                _uiState.update { it.copy(currentUserRole = profile.role) }
            }

            // Load summary
            getAccountSummaryUseCase()
                .onSuccess { summary ->
                    _uiState.update { it.copy(summary = summary) }
                }
                .onFailure { error ->
                    _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                }

            // Load accounts
            loadAccounts()

            _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
        }
    }

    private fun loadAccounts() {
        viewModelScope.launch {
            val type = _uiState.value.selectedTypeFilter
            val status = _uiState.value.selectedStatusFilter

            getAccountsUseCase(accountType = type, status = status)
                .onSuccess { list ->
                    _uiState.update { it.copy(accounts = list) }
                }
                .onFailure { error ->
                    _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                }
        }
    }

    private fun resetAndOpenCreateDialog() {
        _uiState.update {
            it.copy(
                showCreateEditDialog = true,
                editingAccountId = null,
                formName = "",
                formType = AccountType.CASH,
                formAccountNumber = "",
                formBankName = "",
                formBranch = "",
                formAccountHolderName = "",
                formInitialBalance = "0",
                formIsDefault = false,
                formDescription = "",
                formNameError = null,
                formInitialBalanceError = null
            )
        }
    }

    private fun populateAndOpenEditDialog(account: Account) {
        _uiState.update {
            it.copy(
                showCreateEditDialog = true,
                editingAccountId = account.id,
                formName = account.name,
                formType = account.accountType,
                formAccountNumber = account.accountNumber.orEmpty(),
                formBankName = account.bankName.orEmpty(),
                formBranch = account.branch.orEmpty(),
                formAccountHolderName = account.accountHolderName.orEmpty(),
                formInitialBalance = account.initialBalance.toString(),
                formIsDefault = account.isDefault,
                formDescription = account.description.orEmpty(),
                formNameError = null,
                formInitialBalanceError = null
            )
        }
    }

    private fun submitForm() {
        val state = _uiState.value
        val name = state.formName.trim()
        if (name.isEmpty()) {
            _uiState.update { it.copy(formNameError = "Vui lòng nhập tên tài khoản") }
            return
        }

        val editingId = state.editingAccountId
        if (editingId != null) {
            // Edit flow
            _uiState.update { it.copy(isSubmittingForm = true) }
            viewModelScope.launch {
                val params = UpdateAccountParams(
                    name = name,
                    accountNumber = state.formAccountNumber.trim().ifEmpty { null },
                    bankName = state.formBankName.trim().ifEmpty { null },
                    branch = state.formBranch.trim().ifEmpty { null },
                    accountHolderName = state.formAccountHolderName.trim().ifEmpty { null },
                    isDefault = state.formIsDefault,
                    description = state.formDescription.trim().ifEmpty { null }
                )
                updateAccountUseCase(editingId, params)
                    .onSuccess {
                        _uiState.update { it.copy(isSubmittingForm = false, showCreateEditDialog = false) }
                        _uiEffect.send(AccountUiEffect.ShowToast("Cập nhật tài khoản thành công"))
                        loadData(isRefresh = true)
                    }
                    .onFailure { error ->
                        _uiState.update { it.copy(isSubmittingForm = false) }
                        _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                    }
            }
        } else {
            // Create flow
            val balance = state.formInitialBalance.toLongOrNull()
            if (balance == null || balance < 0) {
                _uiState.update { it.copy(formInitialBalanceError = "Số dư ban đầu không hợp lệ") }
                return
            }

            _uiState.update { it.copy(isSubmittingForm = true) }
            viewModelScope.launch {
                val params = CreateAccountParams(
                    name = name,
                    accountType = state.formType,
                    accountNumber = state.formAccountNumber.trim().ifEmpty { null },
                    bankName = state.formBankName.trim().ifEmpty { null },
                    branch = state.formBranch.trim().ifEmpty { null },
                    accountHolderName = state.formAccountHolderName.trim().ifEmpty { null },
                    initialBalance = balance,
                    isDefault = state.formIsDefault,
                    description = state.formDescription.trim().ifEmpty { null }
                )
                createAccountUseCase(params)
                    .onSuccess {
                        _uiState.update { it.copy(isSubmittingForm = false, showCreateEditDialog = false) }
                        _uiEffect.send(AccountUiEffect.ShowToast("Tạo tài khoản mới thành công"))
                        loadData(isRefresh = true)
                    }
                    .onFailure { error ->
                        _uiState.update { it.copy(isSubmittingForm = false) }
                        _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                    }
            }
        }
    }

    private fun populateAndOpenAdjustDialog(account: Account) {
        _uiState.update {
            it.copy(
                showAdjustDialog = true,
                adjustingAccount = account,
                adjustBalanceInput = account.currentBalance.toString(),
                adjustReasonInput = "",
                adjustBalanceError = null,
                adjustReasonError = null
            )
        }
    }

    private fun submitAdjust() {
        val state = _uiState.value
        val account = state.adjustingAccount ?: return
        val newBalance = state.adjustBalanceInput.toLongOrNull()
        if (newBalance == null || newBalance < 0) {
            _uiState.update { it.copy(adjustBalanceError = "Số dư điều chỉnh không hợp lệ") }
            return
        }

        val reason = state.adjustReasonInput.trim()
        if (reason.length < 3) {
            _uiState.update { it.copy(adjustReasonError = "Vui lòng nhập lý do điều chỉnh (tối thiểu 3 ký tự)") }
            return
        }

        _uiState.update { it.copy(isSubmittingAdjust = true) }
        viewModelScope.launch {
            val params = AdjustAccountBalanceParams(
                adjustedBalance = newBalance,
                reason = reason
            )
            adjustAccountBalanceUseCase(account.id, params)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingAdjust = false, showAdjustDialog = false, adjustingAccount = null) }
                    _uiEffect.send(AccountUiEffect.ShowToast("Cân đối số dư quỹ thành công"))
                    loadData(isRefresh = true)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isSubmittingAdjust = false) }
                    _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                }
        }
    }

    private fun confirmCloseAccount() {
        val account = _uiState.value.closingAccount ?: return
        _uiState.update { it.copy(isClosing = true) }
        viewModelScope.launch {
            closeAccountUseCase(account.id)
                .onSuccess { result ->
                    _uiState.update { it.copy(isClosing = false, showCloseConfirmDialog = false, closingAccount = null) }
                    _uiEffect.send(AccountUiEffect.ShowToast(result.message))
                    loadData(isRefresh = true)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isClosing = false) }
                    _uiEffect.send(AccountUiEffect.ShowToast(error.message))
                }
        }
    }
}
