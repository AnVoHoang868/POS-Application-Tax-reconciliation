package com.pos.tax.reconciliation.ui.feature.overview

data class OverviewUiState(
    val timeFilter: String = "Hôm nay",
    val revenue: String = "0 đ",
    val profit: String = "0 đ",
    val expense: String = "0 đ",
    val netCollected: String = "0 đ",
    /** Tổng còn nợ nhà cung cấp; "—" khi chưa tải được. Chỉ hiện với người có quyền debt.pay. */
    val debt: String = "—",
    val showDebt: Boolean = false,
    val stockCount: String = "0",
    val selectedYearMonth: String = "tháng 9 năm 2026",
    val isLoading: Boolean = false
)

sealed interface OverviewUiEvent {
    data class OnTimeFilterSelected(val filter: String) : OverviewUiEvent
    data object OnScreenResumed : OverviewUiEvent
    data object OnQuickActionSell: OverviewUiEvent
    data object OnQuickActionImport : OverviewUiEvent
    data object OnQuickActionExpense : OverviewUiEvent
}

sealed interface OverviewUiEffect {
    data object NavigateToPos : OverviewUiEffect
    data object NavigateToImports : OverviewUiEffect
    data class ShowToast(val message: String) : OverviewUiEffect
}
