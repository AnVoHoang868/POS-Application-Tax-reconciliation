package com.pos.tax.reconciliation.ui.feature.dashboard

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.navigation.BottomNavItem
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination

/** Màn mở từ menu Thêm và hiển thị trong khung Dashboard: không có tab riêng trên thanh dưới. */
private val MORE_SUB_ROUTES = emptySet<String>() // The AI chat (M13) is now its own route, like Warranty (M6).

/** Which header the Dashboard shows: the full greeting header (More tab) or a compact one with the tab title. */
sealed interface DashboardHeaderKind {
    data object Greeting : DashboardHeaderKind
    data class Tab(@StringRes val titleRes: Int) : DashboardHeaderKind
}

/** Pure choice of header by route. The More tab (and its sub screens) keeps the greeting; other tabs show their title. */
fun dashboardHeaderKind(route: String): DashboardHeaderKind = when (route) {
    ScreenDestination.Pos.route -> DashboardHeaderKind.Tab(R.string.nav_pos)
    ScreenDestination.Reconciliation.route -> DashboardHeaderKind.Tab(R.string.nav_reconciliation)
    ScreenDestination.MoreMenu.route -> DashboardHeaderKind.Greeting
    else -> if (route in MORE_SUB_ROUTES) DashboardHeaderKind.Greeting else DashboardHeaderKind.Tab(R.string.nav_overview)
}

data class DashboardUiState(
    val currentRole: UserRole = UserRole.ADMIN,
    val storeName: String = "",
    val userName: String = "User",
    val avatarUrl: String? = null,
    val availableNavItems: List<BottomNavItem> = emptyList(),
    val selectedRoute: String = "",
    /** Has the `ai.use` flag: the "Hỏi trợ lý" floating button shows on Overview. */
    val canUseAi: Boolean = false,
    /** Số thông báo chưa đọc, hiện trên chuông. */
    val unreadNotifications: Int = 0
) {
    /** The floating AI button lives on Overview only, and only for people who may use the assistant. */
    val showAiFab: Boolean get() = canUseAi && selectedRoute == ScreenDestination.Overview.route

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
