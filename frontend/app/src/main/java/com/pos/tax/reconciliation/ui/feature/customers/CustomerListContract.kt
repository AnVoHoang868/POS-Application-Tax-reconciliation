package com.pos.tax.reconciliation.ui.feature.customers

import com.pos.tax.reconciliation.domain.model.customer.Customer

data class CustomerListUiState(
    val canCreate: Boolean = false,
    val query: String = "",
    /** null = tất cả; "ACTIVE" hoặc "INACTIVE". */
    val status: String? = null,
    val customers: List<Customer> = emptyList(),
    val nextCursor: String? = null,
    val total: Long? = null,
    /** Chỉ hiện điểm tích lũy khi cửa hàng đã bật tích điểm. */
    val loyaltyEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
) {
    val hasActiveFilter: Boolean get() = query.isNotBlank() || status != null
}

sealed interface CustomerListUiEvent {
    data object OnScreenResumed : CustomerListUiEvent
    data object OnRefresh : CustomerListUiEvent
    data class OnQueryChanged(val value: String) : CustomerListUiEvent
    data class OnStatusSelected(val status: String?) : CustomerListUiEvent
    data object OnLoadMore : CustomerListUiEvent
}

sealed interface CustomerListUiEffect {
    data class ShowToast(val message: String) : CustomerListUiEffect
}
