package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.domain.usecase.store.GetStoreUseCase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.core.result.onFailure
import com.pos.tax.reconciliation.core.result.onSuccess
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.repository.NotificationRepository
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
    private val logoutUseCase: LogoutUseCase,
    private val getStoreUseCase: GetStoreUseCase,
    private val permissionChecker: PermissionChecker,
    private val notifications: NotificationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<DashboardUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    private var firstResumeSeen = false

    init {
        loadUserSession()
        viewModelScope.launch {
            notifications.unreadCount.collect { count -> _uiState.update { it.copy(unreadNotifications = count) } }
        }
        viewModelScope.launch { notifications.refreshUnread() }
        viewModelScope.launch {
            permissionChecker.permissions.collect { flags ->
                _uiState.update { it.copy(canUseAi = Permissions.AI_USE in flags) }
            }
        }
    }

    /** Làm mới riêng tên và ảnh đại diện (không đụng tới tab đang chọn). */
    private fun refreshIdentity() {
        viewModelScope.launch {
            getCurrentUserUseCase().onSuccess { profile ->
                _uiState.update {
                    it.copy(userName = profile.fullName.ifEmpty { profile.username }, avatarUrl = profile.avatar)
                }
            }
        }
    }

    private fun loadUserSession() {
        viewModelScope.launch {
            getCurrentUserUseCase()
                .onSuccess { profile ->
                    val role = profile.role
                    val navItems = NavItemRegistry.getItems(permissionChecker.permissions.value)
                    val initialRoute = navItems.firstOrNull { it.route != ScreenDestination.Reconciliation.route }?.route
                        ?: ScreenDestination.Pos.route

                    _uiState.update {
                        it.copy(
                            currentRole = role,
                            userName = profile.fullName.ifEmpty { profile.username },
                            avatarUrl = profile.avatar,
                            availableNavItems = navItems,
                            selectedRoute = initialRoute
                        )
                    }
                    loadStoreName()
                }
                .onFailure {
                    val role = UserRole.STAFF
                    val navItems = NavItemRegistry.getItems(permissionChecker.permissions.value)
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

    /** Lấy tên cửa hàng thật; lỗi thì để trống, header tự hiện tên ứng dụng. */
    private fun loadStoreName() {
        viewModelScope.launch {
            getStoreUseCase().onSuccess { store ->
                _uiState.update { it.copy(storeName = store.name) }
            }
        }
    }

    fun onEvent(event: DashboardUiEvent) {
        when (event) {
            is DashboardUiEvent.OnTabSelected -> {
                _uiState.update { it.copy(selectedRoute = event.route) }
            }
            DashboardUiEvent.OnResume -> {
                // Lần resume đầu trùng với lúc khởi tạo (đã nạp ở init) nên bỏ qua.
                if (firstResumeSeen) refreshIdentity() else firstResumeSeen = true
                viewModelScope.launch { notifications.refreshUnread() }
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
