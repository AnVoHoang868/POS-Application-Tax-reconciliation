package com.pos.tax.reconciliation.ui.feature.more

import com.pos.tax.reconciliation.domain.model.UserRole

data class MoreMenuUiState(
    val role: UserRole = UserRole.ADMIN,
    val storeName: String = "Cửa hàng Hộ Kinh Doanh",
    val userName: String = "User",
    val email: String = "",
    val permissions: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    /** true = tối, false = sáng, null = chưa chọn (theo hệ thống). */
    val darkMode: Boolean? = null
)

sealed interface MoreMenuUiEvent {
    data object OnNavigateToStaff : MoreMenuUiEvent
    data object OnNavigateToWarranty : MoreMenuUiEvent
    data object OnNavigateToProducts : MoreMenuUiEvent
    data object OnNavigateToCustomers : MoreMenuUiEvent
    data object OnNavigateToVouchers : MoreMenuUiEvent
    data object OnNavigateToSuppliers : MoreMenuUiEvent
    data object OnNavigateToSupplierDebts : MoreMenuUiEvent
    data object OnNavigateToImports : MoreMenuUiEvent
    data object OnNavigateToReturns : MoreMenuUiEvent
    data object OnNavigateToStockCounts : MoreMenuUiEvent
    data object OnNavigateToAiChat : MoreMenuUiEvent
    data object OnNavigateToAccounts : MoreMenuUiEvent
    data object OnNavigateToChangePassword : MoreMenuUiEvent
    data object OnNavigateToStoreProfile : MoreMenuUiEvent
    data object OnLogoutClick : MoreMenuUiEvent
    data class OnDarkModeChanged(val enabled: Boolean) : MoreMenuUiEvent
}

sealed interface MoreMenuUiEffect {
    data object NavigateToStaff : MoreMenuUiEffect
    data object NavigateToWarranty : MoreMenuUiEffect
    data object NavigateToProducts : MoreMenuUiEffect
    data object NavigateToCustomers : MoreMenuUiEffect
    data object NavigateToVouchers : MoreMenuUiEffect
    data object NavigateToSuppliers : MoreMenuUiEffect
    data object NavigateToSupplierDebts : MoreMenuUiEffect
    data object NavigateToImports : MoreMenuUiEffect
    data object NavigateToReturns : MoreMenuUiEffect
    data object NavigateToStockCounts : MoreMenuUiEffect
    data object NavigateToAiChat : MoreMenuUiEffect
    data object NavigateToAccounts : MoreMenuUiEffect
    data object NavigateToChangePassword : MoreMenuUiEffect
    data object NavigateToStoreProfile : MoreMenuUiEffect
    data object NavigateToLogin : MoreMenuUiEffect
    data class ShowToast(val message: String) : MoreMenuUiEffect
}
