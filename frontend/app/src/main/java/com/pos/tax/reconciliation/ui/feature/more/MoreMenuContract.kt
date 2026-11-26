package com.pos.tax.reconciliation.ui.feature.more

import com.pos.tax.reconciliation.domain.model.UserRole

data class MoreMenuUiState(
    val role: UserRole = UserRole.ADMIN,
    val storeName: String = "Cửa hàng Hộ Kinh Doanh",
    val userName: String = "User",
    val email: String = "",
    val permissions: Set<String> = emptySet(),
    /** Máy chủ cho phép xem số dư (ADR-M9-0001 D-08); không suy từ vai trò. */
    val canViewBalances: Boolean = false,
    /** Máy chủ cho phép quản lý danh mục thu chi; không có thì chỉ xem danh sách. */
    val canManageExpenseCategories: Boolean = false,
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
    /** M9: nút nhanh Chi tiền (EXPENSE) hoặc Thu tiền (OTHER_INCOME). */
    data class OnNavigateToExpenseForm(val type: com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType) : MoreMenuUiEvent
    data object OnNavigateToExpenseList : MoreMenuUiEvent
    data object OnNavigateToCashbookReport : MoreMenuUiEvent
    data object OnNavigateToTax : MoreMenuUiEvent
    data object OnNavigateToExpenseCategories : MoreMenuUiEvent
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
    data class NavigateToExpenseForm(val type: com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType) : MoreMenuUiEffect
    data object NavigateToExpenseList : MoreMenuUiEffect
    data object NavigateToCashbookReport : MoreMenuUiEffect
    data object NavigateToTax : MoreMenuUiEffect
    data object NavigateToExpenseCategories : MoreMenuUiEffect
    data object NavigateToChangePassword : MoreMenuUiEffect
    data object NavigateToStoreProfile : MoreMenuUiEffect
    data object NavigateToLogin : MoreMenuUiEffect
    data class ShowToast(val message: String) : MoreMenuUiEffect
}

/** Phụ đề hàng "Danh mục thu chi" theo quyền: quản lý được thì "Thêm, sửa, ngừng dùng", không thì chỉ xem. */
@androidx.annotation.StringRes
fun categoriesDescRes(canManage: Boolean): Int =
    if (canManage) com.pos.tax.reconciliation.R.string.m9_more_categories_desc
    else com.pos.tax.reconciliation.R.string.m9_more_categories_desc_view
