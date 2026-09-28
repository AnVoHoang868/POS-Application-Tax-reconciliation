package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.navigation.BottomNavItem

data class DashboardUiState(
    val currentRole: UserRole = UserRole.ADMIN,
    val storeName: String = "Cửa hàng Hộ Kinh Doanh",
    val userName: String = "User",
    val availableNavItems: List<BottomNavItem> = emptyList(),
    val selectedRoute: String = ""
)

sealed interface DashboardUiEvent {
    data class OnTabSelected(val route: String) : DashboardUiEvent
    data object OnLogoutClick : DashboardUiEvent
}

sealed interface DashboardUiEffect {
    data object NavigateToLogin : DashboardUiEffect
    data class ShowToast(val message: String) : DashboardUiEffect
}
