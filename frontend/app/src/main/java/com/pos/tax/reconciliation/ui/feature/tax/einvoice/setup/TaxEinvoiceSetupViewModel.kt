package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.ProviderAccount
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.usecase.tax.DeleteEinvoiceCredentialsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceProviderAccountsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceRegistrationUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.GetEinvoiceUsageUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SaveEinvoiceCredentialsUseCase
import com.pos.tax.reconciliation.domain.usecase.tax.SelectEinvoiceAccountUseCase
import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.currentTaxAccess
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.safeSetupUrl
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.toSetupError
import com.pos.tax.reconciliation.ui.feature.tax.taxAccessFlow
import com.pos.tax.reconciliation.ui.feature.tax.toTaxLoadError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * M11 SePay: kết nối hóa đơn điện tử. Khóa bí mật chỉ đi qua [SaveEinvoiceCredentialsUseCase] một lần và bị xóa khỏi
 * state ngay khi gửi. Màn này không bị khóa bởi gói hết hạn (máy chủ cho nhập khóa khi chỉ đọc) nhưng cần có mạng.
 */
@HiltViewModel
class TaxEinvoiceSetupViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val getRegistration: GetEinvoiceRegistrationUseCase,
    private val saveCredentials: SaveEinvoiceCredentialsUseCase,
    private val deleteCredentials: DeleteEinvoiceCredentialsUseCase,
    private val selectAccount: SelectEinvoiceAccountUseCase,
    private val getAccounts: GetEinvoiceProviderAccountsUseCase,
    private val getUsage: GetEinvoiceUsageUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(TaxEinvoiceSetupUiState(access = permissionChecker.currentTaxAccess()))
    val uiState: StateFlow<TaxEinvoiceSetupUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<TaxEinvoiceSetupUiEffect>(Channel.BUFFERED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var autoLoaded = false

    init {
        viewModelScope.launch { permissionChecker.taxAccessFlow().collect { onAccess(it) } }
    }

    private fun onAccess(access: TaxAccess) {
        _uiState.update { it.copy(access = access) }
        if (!access.permissionsLoaded) return
        if (!access.canView) {
            autoLoaded = false
            loadJob?.cancel()
            _uiState.update { it.copy(registration = null, isLoading = false) }
        } else if (!autoLoaded) {
            load()
        }
    }

    fun onEvent(event: TaxEinvoiceSetupUiEvent) {
        when (event) {
            is TaxEinvoiceSetupUiEvent.OnClientIdChanged ->
                _uiState.update { it.copy(clientId = event.value.take(CLIENT_ID_MAX), formError = null) }
            is TaxEinvoiceSetupUiEvent.OnSecretChanged ->
                _uiState.update { it.copy(clientSecret = event.value.take(CLIENT_SECRET_MAX), formError = null) }
            TaxEinvoiceSetupUiEvent.OnToggleSecretVisible -> _uiState.update { it.copy(secretVisible = !it.secretVisible) }
            TaxEinvoiceSetupUiEvent.OnSaveCredentials -> save()
            TaxEinvoiceSetupUiEvent.OnAskDelete -> if (_uiState.value.canDelete) _uiState.update { it.copy(confirmDelete = true) }
            TaxEinvoiceSetupUiEvent.OnDismissDelete -> _uiState.update { it.copy(confirmDelete = false) }
            TaxEinvoiceSetupUiEvent.OnConfirmDelete -> delete()
            is TaxEinvoiceSetupUiEvent.OnSelectAccount -> selectAccountId(event.accountId)
            is TaxEinvoiceSetupUiEvent.OnSelectTemplate -> _uiState.update { it.copy(selectedTemplateKey = event.templateKey, formError = null) }
            TaxEinvoiceSetupUiEvent.OnConfirmSelection -> confirmSelection()
            TaxEinvoiceSetupUiEvent.OnRefresh -> if (canCall()) load()
            TaxEinvoiceSetupUiEvent.OnOpenSetupUrl -> openSetupUrl()
            is TaxEinvoiceSetupUiEvent.OnConnectivityChanged -> _uiState.update { it.copy(isOnline = event.online) }
            TaxEinvoiceSetupUiEvent.OnBack -> emit(TaxEinvoiceSetupUiEffect.NavigateBack)
        }
    }

    private fun emit(effect: TaxEinvoiceSetupUiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }

    private fun canCall(): Boolean = _uiState.value.let { it.access.permissionsLoaded && it.canView }

    private fun load() {
        if (!canCall()) return
        autoLoaded = true
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val result = getRegistration()) {
                is AppResult.Success -> {
                    apply(result.data)
                    _uiState.update { it.copy(isLoading = false) }
                    loadExtras(result.data)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = result.error.toTaxLoadError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    /**
     * Phần phụ sau khi biết trạng thái: danh sách tài khoản khi cần chọn mà chưa có, hạn ngạch khi đã có khóa.
     * Lỗi ở đây không chặn màn: chỉ thiếu thông tin phụ.
     */
    private suspend fun loadExtras(reg: EinvoiceRegistration) {
        val s = _uiState.value
        val status = reg.setup.status
        if (status == SetupStatus.NEEDS_SELECTION && s.canManage && s.accounts.isEmpty()) {
            (getAccounts() as? AppResult.Success)?.data?.let { data ->
                _uiState.update { withAccounts(it, data.accounts).copy(quotaRemaining = data.quotaRemaining ?: it.quotaRemaining) }
            }
        }
        if ((status == SetupStatus.READY || status == SetupStatus.SUSPENDED) && reg.setup.credentialsSaved) {
            (getUsage() as? AppResult.Success)?.data?.let { usage -> _uiState.update { it.copy(quotaRemaining = usage.quotaRemaining) } }
        }
    }

    /** Ghi trạng thái mới từ máy chủ; danh sách tài khoản của PUT thay danh sách cũ. */
    private fun apply(reg: EinvoiceRegistration) {
        _uiState.update { withAccounts(it.copy(registration = reg), reg.setup.accounts) }
    }

    private fun withAccounts(s: TaxEinvoiceSetupUiState, accounts: List<ProviderAccount>): TaxEinvoiceSetupUiState {
        if (accounts.isEmpty()) return s.copy(accounts = emptyList(), selectedAccountId = null, selectedTemplateKey = null)
        val account = accounts.singleOrNull()
        val template = account?.templates?.singleOrNull()
        return s.copy(accounts = accounts, selectedAccountId = account?.id, selectedTemplateKey = template?.key)
    }

    private fun selectAccountId(id: String) = _uiState.update { s ->
        val template = s.accounts.firstOrNull { it.id == id }?.templates?.singleOrNull()
        s.copy(selectedAccountId = id, selectedTemplateKey = template?.key, formError = null)
    }

    /** Nhập khóa. Xóa khóa bí mật khỏi state ngay khi gửi, kể cả khi lỗi (người dùng gõ lại). */
    private fun save() {
        val s = _uiState.value
        if (!s.canSave) return
        val clientId = s.clientId.trim()
        val secret = s.clientSecret.trim()
        if (clientId.isEmpty() || secret.isEmpty()) return
        _uiState.update { it.copy(isSaving = true, formError = null, clientSecret = "", secretVisible = false) }
        viewModelScope.launch {
            when (val result = saveCredentials(clientId, secret)) {
                is AppResult.Success -> {
                    apply(result.data)
                    _uiState.update { it.copy(isSaving = false, clientId = "", formError = null) }
                    _uiEffect.send(TaxEinvoiceSetupUiEffect.ShowMessage(savedMessage(result.data.setup.status)))
                    loadExtras(result.data)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isSaving = false, formError = result.error.toSetupError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun savedMessage(status: SetupStatus): Int = when (status) {
        SetupStatus.READY -> R.string.m11_sepay_saved_ready
        SetupStatus.NEEDS_SELECTION -> R.string.m11_sepay_saved_needs_selection
        else -> R.string.m11_sepay_saved
    }

    private fun delete() {
        if (!_uiState.value.canDelete) return
        _uiState.update { it.copy(isDeleting = true, confirmDelete = false, formError = null) }
        viewModelScope.launch {
            when (val result = deleteCredentials()) {
                is AppResult.Success -> {
                    apply(result.data)
                    _uiState.update { it.copy(isDeleting = false, quotaRemaining = null) }
                    _uiEffect.send(TaxEinvoiceSetupUiEffect.ShowMessage(R.string.m11_sepay_deleted))
                }
                is AppResult.Failure -> _uiState.update { it.copy(isDeleting = false, formError = result.error.toSetupError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun confirmSelection() {
        val s = _uiState.value
        val selection = s.selection ?: return
        if (!s.canConfirmSelection) return
        _uiState.update { it.copy(isSelecting = true, formError = null) }
        viewModelScope.launch {
            when (val result = selectAccount(selection)) {
                is AppResult.Success -> {
                    apply(result.data)
                    _uiState.update { it.copy(isSelecting = false) }
                    _uiEffect.send(TaxEinvoiceSetupUiEffect.ShowMessage(R.string.m11_sepay_selection_saved))
                    loadExtras(result.data)
                }
                is AppResult.Failure -> _uiState.update { it.copy(isSelecting = false, formError = result.error.toSetupError()) }
                AppResult.Loading -> Unit
            }
        }
    }

    private fun openSetupUrl() {
        val url = safeSetupUrl(_uiState.value.setup?.setupUrl) ?: return
        emit(TaxEinvoiceSetupUiEffect.OpenUrl(url))
    }
}
