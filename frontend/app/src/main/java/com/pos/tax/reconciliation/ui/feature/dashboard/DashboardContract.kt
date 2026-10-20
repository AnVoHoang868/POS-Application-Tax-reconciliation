package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.navigation.BottomNavItem

data class DashboardUiState(
    val currentRole: UserRole = UserRole.ADMIN,
    val storeName: String = "",
    val userName: String = "User",
    val avatarUrl: String? = null,
    val availableNavItems: List<BottomNavItem> = emptyList(),
    val selectedRoute: String = ""
)

sealed interface DashboardUiEvent {
    data class OnTabSelected(val route: String) : DashboardUiEvent
    data object OnLogoutClick : DashboardUiEvent
    /** Quay lại màn hình (vd. từ Hồ sơ): nạp lại tên và ảnh đại diện. */
    data object OnResume : DashboardUiEvent
}

sealed interface DashboardUiEffect {
    data object NavigateToLogin : DashboardUiEffect
    data class ShowToast(val message: String) : DashboardUiEffect
}
