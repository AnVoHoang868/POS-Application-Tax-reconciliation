package com.pos.tax.reconciliation.ui.feature.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.util.UuidV7
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.model.account.CreateAccountParams
import com.pos.tax.reconciliation.domain.model.account.TransferParams
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.usecase.account.AdjustAccountBalanceUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CloseAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.CreateAccountUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountSummaryUseCase
import com.pos.tax.reconciliation.domain.usecase.account.GetAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.TransferBetweenAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.account.UpdateAccountUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val getAccountsUseCase: GetAccountsUseCase,
    private val getAccountSummaryUseCase: GetAccountSummaryUseCase,
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountUseCase: UpdateAccountUseCase,
    private val adjustAccountBalanceUseCase: AdjustAccountBalanceUseCase,
    private val transferUseCase: TransferBetweenAccountsUseCase,
    private val closeAccountUseCase: CloseAccountUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<AccountUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        // Theo cờ mới nhất của máy chủ (CR-M9-03): mất quyền thì ẩn, có lại quyền thì tải lại.
        viewModelScope.launch {
            combine(permissionChecker.permissions, permissionChecker.canViewBalances) { _, viewer -> viewer }
                .distinctUntilChanged()
                .collect { viewer -> applyPermissions(viewer) }
        }
    }

    private fun applyPermissions(canView: Boolean) {
        val manage = permissionChecker.has(Permissions.ACCOUNT_MANAGE)
        val write = permissionChecker.has(Permissions.CASHBOOK_WRITE)
        // Xem tài khoản và số dư theo can_view_balances do máy chủ trả (ADR-M9-0001 D-08), không theo cashbook.write.
        // Chuyển quỹ chỉ cho người can_view_balances (máy chủ trả 403 với STAFF được cấp cashbook.write).
        val wasViewer = _uiState.value.canView
        _uiState.update {
            if (canView) it.copy(canManage = manage, canTransfer = write, canView = true)
            else AccountUiState(canManage = manage, canTransfer = false, canView = false)
        }
        if (canView && !wasViewer) loadData()
    }

    private fun str(id: Int) = context.getString(id)

    fun onEvent(event: AccountUiEvent) {
        when (event) {
            AccountUiEvent.OnRefresh -> loadData(isRefresh = true)
            AccountUiEvent.OnToggleBalanceVisibility -> _uiState.update { it.copy(isBalanceHidden = !it.isBalanceHidden) }
            is AccountUiEvent.OnFilterTypeSelected -> {
                _uiState.update { it.copy(selectedTypeFilter = event.type) }
                loadAccounts()
            }

            AccountUiEvent.OnOpenCreateDialog -> openCreate()
            is AccountUiEvent.OnOpenEditDialog -> openEdit(event.account)
            AccountUiEvent.OnDismissCreateEditDialog -> _uiState.update {
                it.copy(showCreateEditDialog = false, formNameError = null, formBankError = null, formInitialBalanceError = null)
            }
            is AccountUiEvent.OnFormNameChanged -> _uiState.update { it.copy(formName = event.value, formNameError = null) }
            is AccountUiEvent.OnFormTypeChanged -> _uiState.update { it.copy(formType = event.type, formBankError = null) }
            is AccountUiEvent.OnFormBankCodeChanged -> _uiState.update { it.copy(formBankCode = event.value, formBankError = null) }
            is AccountUiEvent.OnFormAccountNumberChanged -> _uiState.update { it.copy(formAccountNumber = event.value, formBankError = null) }
            is AccountUiEvent.OnFormBankNameChanged -> _uiState.update { it.copy(formBankName = event.value) }
            is AccountUiEvent.OnFormBranchChanged -> _uiState.update { it.copy(formBranch = event.value) }
            is AccountUiEvent.OnFormHolderNameChanged -> _uiState.update { it.copy(formAccountHolderName = event.value) }
            is AccountUiEvent.OnFormInitialBalanceChanged -> _uiState.update { it.copy(formInitialBalance = event.value, formInitialBalanceError = null) }
            is AccountUiEvent.OnFormIsDefaultChanged -> _uiState.update { it.copy(formIsDefault = event.value) }
            AccountUiEvent.OnSubmitForm -> submitForm()

            is AccountUiEvent.OnOpenAdjustDialog -> _uiState.update {
                it.copy(
                    showAdjustDialog = true, adjustingAccount = event.account, adjustRequestId = UuidV7.generate(),
                    adjustBalanceInput = event.account.currentBalance.toString(), adjustReasonInput = "",
                    adjustBalanceError = null, adjustReasonError = null
                )
            }
            AccountUiEvent.OnDismissAdjustDialog -> _uiState.update {
                it.copy(showAdjustDialog = false, adjustBalanceError = null, adjustReasonError = null)
            }
            // Đổi nội dung thì sinh id mới: một yêu cầu đã chốt trên máy chủ không bị gửi lại với số liệu khác.
            is AccountUiEvent.OnAdjustBalanceChanged -> _uiState.update {
                it.copy(adjustBalanceInput = event.value, adjustBalanceError = null, adjustRequestId = UuidV7.generate())
            }
            is AccountUiEvent.OnAdjustReasonChanged -> _uiState.update {
                it.copy(adjustReasonInput = event.value, adjustReasonError = null, adjustRequestId = UuidV7.generate())
            }
            AccountUiEvent.OnSubmitAdjust -> submitAdjust()

            is AccountUiEvent.OnOpenTransferDialog -> _uiState.update {
                it.copy(
                    showTransferDialog = true, transferFrom = event.account, transferToId = null,
                    transferRequestId = UuidV7.generate(), transferAmountInput = "", transferNoteInput = "",
                    transferAmountError = null, transferToError = null
                )
            }
            AccountUiEvent.OnDismissTransferDialog -> _uiState.update {
                it.copy(showTransferDialog = false, transferAmountError = null, transferToError = null)
            }
            is AccountUiEvent.OnTransferToSelected -> _uiState.update {
                it.copy(transferToId = event.accountId, transferToError = null, transferRequestId = UuidV7.generate())
            }
            is AccountUiEvent.OnTransferAmountChanged -> _uiState.update {
                it.copy(transferAmountInput = event.value, transferAmountError = null, transferRequestId = UuidV7.generate())
            }
            is AccountUiEvent.OnTransferNoteChanged -> _uiState.update {
                it.copy(transferNoteInput = event.value, transferRequestId = UuidV7.generate())
            }
            AccountUiEvent.OnSubmitTransfer -> submitTransfer()

            is AccountUiEvent.OnOpenCloseConfirmDialog -> _uiState.update {
                it.copy(showCloseConfirmDialog = true, closingAccount = event.account)
            }
            AccountUiEvent.OnDismissCloseConfirmDialog -> _uiState.update {
                it.copy(showCloseConfirmDialog = false, closingAccount = null)
            }
            AccountUiEvent.OnConfirmCloseAccount -> confirmClose()
        }
    }

    private fun toast(message: String) = viewModelScope.launch { _uiEffect.send(AccountUiEffect.ShowToast(message)) }

    private fun loadData(isRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { if (isRefresh) it.copy(isRefreshing = true) else it.copy(isLoading = true) }
            getAccountSummaryUseCase()
                .onSuccess { s -> _uiState.update { it.copy(summary = s) } }
                .onFailure { toast(it.message) }
            loadAccountsNow()
            _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
        }
    }

    private fun loadAccounts() {
        viewModelScope.launch { loadAccountsNow() }
    }

    private suspend fun loadAccountsNow() {
        val s = _uiState.value
        getAccountsUseCase(accountType = s.selectedTypeFilter, status = s.selectedStatusFilter)
            .onSuccess { list -> _uiState.update { it.copy(accounts = list) } }
            .onFailure { toast(it.message) }
    }

    private fun openCreate() {
        _uiState.update {
            it.copy(
                showCreateEditDialog = true, editingAccountId = null, formName = "", formType = AccountType.CASH,
                formBankCode = "", formAccountNumber = "", formBankName = "", formBranch = "",
                formAccountHolderName = "", formInitialBalance = "0", formIsDefault = false,
                formNameError = null, formBankError = null, formInitialBalanceError = null
            )
        }
    }

    private fun openEdit(account: Account) {
        _uiState.update {
            it.copy(
                showCreateEditDialog = true, editingAccountId = account.id, formName = account.name,
                formType = account.accountType, formBankCode = account.bankCode.orEmpty(),
                formAccountNumber = account.accountNumber.orEmpty(), formBankName = account.bankName.orEmpty(),
                formBranch = account.branch.orEmpty(), formAccountHolderName = account.accountHolderName.orEmpty(),
                formInitialBalance = account.initialBalance.toString(), formIsDefault = account.isDefault,
                formNameError = null, formBankError = null, formInitialBalanceError = null
            )
        }
    }

    private fun submitForm() {
        val s = _uiState.value
        val name = s.formName.trim()
        if (name.isEmpty()) {
            _uiState.update { it.copy(formNameError = str(R.string.m1_acc_err_name_required)) }
            return
        }
        val bankCode = s.formBankCode.trim().ifEmpty { null }
        val number = s.formAccountNumber.trim().ifEmpty { null }
        if (s.formType == AccountType.BANK && (bankCode == null || number == null)) {
            _uiState.update { it.copy(formBankError = str(R.string.m1_acc_err_bank_required)) }
            return
        }
        val editingId = s.editingAccountId
        if (editingId != null) {
            _uiState.update { it.copy(isSubmittingForm = true) }
            viewModelScope.launch {
                val params = UpdateAccountParams(
                    name = name, bankCode = bankCode, accountNumber = number,
                    bankName = s.formBankName.trim().ifEmpty { null },
                    branch = s.formBranch.trim().ifEmpty { null },
                    accountHolderName = s.formAccountHolderName.trim().ifEmpty { null },
                    isDefault = s.formIsDefault
                )
                updateAccountUseCase(editingId, params)
                    .onSuccess {
                        _uiState.update { it.copy(isSubmittingForm = false, showCreateEditDialog = false) }
                        toast(str(R.string.m1_acc_updated))
                        loadData(isRefresh = true)
                    }
                    .onFailure {
                        _uiState.update { it.copy(isSubmittingForm = false) }
                        toast(it.message)
                    }
            }
        } else {
            val balance = s.formInitialBalance.toLongOrNull()
            if (balance == null || balance < 0) {
                _uiState.update { it.copy(formInitialBalanceError = str(R.string.m1_acc_err_balance_invalid)) }
                return
            }
            _uiState.update { it.copy(isSubmittingForm = true) }
            viewModelScope.launch {
                val params = CreateAccountParams(
                    name = name, accountType = s.formType, bankCode = bankCode, accountNumber = number,
                    bankName = s.formBankName.trim().ifEmpty { null },
                    accountHolderName = s.formAccountHolderName.trim().ifEmpty { null },
                    branch = s.formBranch.trim().ifEmpty { null },
                    initialBalance = balance, isDefault = s.formIsDefault
                )
                createAccountUseCase(params)
                    .onSuccess {
                        _uiState.update { it.copy(isSubmittingForm = false, showCreateEditDialog = false) }
                        toast(str(R.string.m1_acc_created))
                        loadData(isRefresh = true)
                    }
                    .onFailure {
                        _uiState.update { it.copy(isSubmittingForm = false) }
                        toast(it.message)
                    }
            }
        }
    }

    private fun submitAdjust() {
        val s = _uiState.value
        val account = s.adjustingAccount ?: return
        val actual = s.adjustBalanceInput.toLongOrNull()
        if (actual == null || actual < 0) {
            _uiState.update { it.copy(adjustBalanceError = str(R.string.m1_acc_err_balance_invalid)) }
            return
        }
        val reason = s.adjustReasonInput.trim()
        if (reason.length < 3) {
            _uiState.update { it.copy(adjustReasonError = str(R.string.m1_acc_err_reason_short)) }
            return
        }
        _uiState.update { it.copy(isSubmittingAdjust = true) }
        viewModelScope.launch {
            adjustAccountBalanceUseCase(account.id, AdjustAccountBalanceParams(s.adjustRequestId, actual, reason))
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingAdjust = false, showAdjustDialog = false, adjustingAccount = null) }
                    toast(str(R.string.m1_acc_adjusted))
                    loadData(isRefresh = true)
                }
                .onFailure {
                    _uiState.update { it.copy(isSubmittingAdjust = false) }
                    toast(it.message)
                }
        }
    }

    private fun submitTransfer() {
        val s = _uiState.value
        val from = s.transferFrom ?: return
        val toId = s.transferToId
        if (toId == null) {
            _uiState.update { it.copy(transferToError = str(R.string.m1_acc_err_transfer_to_required)) }
            return
        }
        val amount = s.transferAmountInput.toLongOrNull()
        if (amount == null || amount <= 0) {
            _uiState.update { it.copy(transferAmountError = str(R.string.m1_acc_err_transfer_amount)) }
            return
        }
        _uiState.update { it.copy(isSubmittingTransfer = true) }
        viewModelScope.launch {
            val params = TransferParams(
                requestId = s.transferRequestId, fromAccountId = from.id, toAccountId = toId,
                amount = amount, note = s.transferNoteInput.trim().ifEmpty { null }
            )
            transferUseCase(params)
                .onSuccess {
                    _uiState.update { it.copy(isSubmittingTransfer = false, showTransferDialog = false, transferFrom = null) }
                    toast(str(R.string.m1_acc_transferred))
                    loadData(isRefresh = true)
                }
                .onFailure {
                    _uiState.update { it.copy(isSubmittingTransfer = false) }
                    toast(it.message)
                }
        }
    }

    private fun confirmClose() {
        val account = _uiState.value.closingAccount ?: return
        _uiState.update { it.copy(isClosing = true) }
        viewModelScope.launch {
            closeAccountUseCase(account.id)
                .onSuccess {
                    _uiState.update { it.copy(isClosing = false, showCloseConfirmDialog = false, closingAccount = null) }
                    toast(str(R.string.m1_acc_closed))
                    loadData(isRefresh = true)
                }
                .onFailure {
                    _uiState.update { it.copy(isClosing = false, showCloseConfirmDialog = false, closingAccount = null) }
                    toast(it.message)
                }
        }
    }
}
