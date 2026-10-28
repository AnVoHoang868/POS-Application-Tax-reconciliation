package com.pos.tax.reconciliation.ui.feature.dashboard

import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.navigation.BottomNavItem
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination

/** Màn mở từ menu Thêm và hiển thị trong khung Dashboard: không có tab riêng trên thanh dưới. */
private val MORE_SUB_ROUTES = setOf(
    ScreenDestination.Warranty.route,
    ScreenDestination.AiChat.route
)

data class DashboardUiState(
    val currentRole: UserRole = UserRole.ADMIN,
    val storeName: String = "",
    val userName: String = "User",
    val avatarUrl: String? = null,
    val availableNavItems: List<BottomNavItem> = emptyList(),
    val selectedRoute: String = ""
) {
    /** Đang ở một màn con của menu Thêm: nút Back quay về menu Thêm. */
    val isMoreSubScreen: Boolean get() = selectedRoute in MORE_SUB_ROUTES

    /** Tab sáng trên thanh dưới: màn con của menu Thêm vẫn tính là tab "xem thêm". */
    val bottomBarSelectedRoute: String
        get() = if (isMoreSubScreen) ScreenDestination.MoreMenu.route else selectedRoute
}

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
