package com.pos.tax.reconciliation.ui.feature.more

import com.pos.tax.reconciliation.data.local.datastore.ThemePreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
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
class MoreMenuViewModel @Inject constructor(
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val getStoreUseCase: GetStoreUseCase,
    private val logoutUseCase: LogoutUseCase,
    private val themePreferences: ThemePreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(MoreMenuUiState())
    val uiState: StateFlow<MoreMenuUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<MoreMenuUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadUserProfile()
        viewModelScope.launch {
            themePreferences.darkModeFlow.collect { dark -> _uiState.update { it.copy(darkMode = dark) } }
        }
    }

    private fun loadUserProfile() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            getCurrentUserUseCase()
                .onSuccess { profile ->
                    _uiState.update {
                        it.copy(
                            role = profile.role,
                            permissions = profile.permissions,
                            canViewBalances = profile.canViewBalances,
                            canManageExpenseCategories = profile.canManageExpenseCategories,
                            storeName = "Hộ Kinh Doanh (${profile.storeId})",
                            userName = profile.fullName.ifEmpty { profile.username },
                            email = profile.email ?: profile.username,
                            isLoading = false
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isLoading = false) }
                }
            getStoreUseCase().onSuccess { store ->
                _uiState.update { it.copy(storeName = store.name) }
            }
        }
    }

    fun onEvent(event: MoreMenuUiEvent) {
        when (event) {
            MoreMenuUiEvent.OnNavigateToStaff -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToStaff) }
            MoreMenuUiEvent.OnNavigateToWarranty -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToWarranty) }
            MoreMenuUiEvent.OnNavigateToProducts -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToProducts) }
            MoreMenuUiEvent.OnNavigateToCustomers -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToCustomers) }
            MoreMenuUiEvent.OnNavigateToVouchers -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToVouchers) }
            MoreMenuUiEvent.OnNavigateToSuppliers -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToSuppliers) }
            MoreMenuUiEvent.OnNavigateToSupplierDebts -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToSupplierDebts) }
            MoreMenuUiEvent.OnNavigateToImports -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToImports) }
            MoreMenuUiEvent.OnNavigateToReturns -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToReturns) }
            MoreMenuUiEvent.OnNavigateToStockCounts -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToStockCounts) }
            MoreMenuUiEvent.OnNavigateToAiChat -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToAiChat) }
            MoreMenuUiEvent.OnNavigateToChangePassword -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToChangePassword) }
            MoreMenuUiEvent.OnNavigateToStoreProfile -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToStoreProfile) }
            MoreMenuUiEvent.OnNavigateToAccounts -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToAccounts) }
            is MoreMenuUiEvent.OnNavigateToExpenseForm -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToExpenseForm(event.type)) }
            MoreMenuUiEvent.OnNavigateToExpenseList -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToExpenseList) }
            MoreMenuUiEvent.OnNavigateToCashbookReport -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToCashbookReport) }
            MoreMenuUiEvent.OnNavigateToTax -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToTax) }
            MoreMenuUiEvent.OnNavigateToExpenseCategories -> viewModelScope.launch { _uiEffect.send(MoreMenuUiEffect.NavigateToExpenseCategories) }
            is MoreMenuUiEvent.OnDarkModeChanged -> viewModelScope.launch { themePreferences.setDarkMode(event.enabled) }
            MoreMenuUiEvent.OnLogoutClick -> {
                viewModelScope.launch {
                    logoutUseCase()
                    _uiEffect.send(MoreMenuUiEffect.NavigateToLogin)
                }
            }
        }
    }
}
