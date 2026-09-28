package com.pos.tax.reconciliation.ui.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.auth.LogoutUseCase
import com.pos.tax.reconciliation.ui.navigation.NavItemRegistry
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination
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
class DashboardViewModel @Inject constructor(
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val logoutUseCase: LogoutUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<DashboardUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadUserSession()
    }

    private fun loadUserSession() {
        viewModelScope.launch {
            getCurrentUserUseCase()
                .onSuccess { profile ->
                    val role = profile.role
                    val navItems = NavItemRegistry.getItemsForRole(role)
                    val initialRoute = navItems.firstOrNull()?.route ?: ScreenDestination.Pos.route

                    _uiState.update {
                        it.copy(
                            currentRole = role,
                            storeName = "Hộ Kinh Doanh (${profile.storeId})",
                            userName = profile.fullName.ifEmpty { profile.username },
                            availableNavItems = navItems,
                            selectedRoute = initialRoute
                        )
                    }
                }
                .onFailure {
                    val role = UserRole.STAFF
                    val navItems = NavItemRegistry.getItemsForRole(role)
                    _uiState.update {
                        it.copy(
                            currentRole = role,
                            availableNavItems = navItems,
                            selectedRoute = ScreenDestination.Pos.route
                        )
                    }
                }
        }
    }

    fun onEvent(event: DashboardUiEvent) {
        when (event) {
            is DashboardUiEvent.OnTabSelected -> {
                _uiState.update { it.copy(selectedRoute = event.route) }
            }
            DashboardUiEvent.OnLogoutClick -> {
                viewModelScope.launch {
                    logoutUseCase()
                    _uiEffect.send(DashboardUiEffect.NavigateToLogin)
                }
            }
        }
    }
}
