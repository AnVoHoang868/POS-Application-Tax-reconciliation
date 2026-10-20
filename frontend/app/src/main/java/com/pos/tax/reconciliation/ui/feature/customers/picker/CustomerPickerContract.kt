package com.pos.tax.reconciliation.ui.feature.customers.picker

import com.pos.tax.reconciliation.domain.model.customer.Customer

data class CustomerPickerUiState(
    val query: String = "",
    val customers: List<Customer> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
)

sealed interface CustomerPickerUiEvent {
    /** Mỗi lần mở bảng chọn thì tải lại để thấy khách vừa thêm. */
    data object OnShown : CustomerPickerUiEvent
    data class OnQueryChanged(val value: String) : CustomerPickerUiEvent
    data object OnLoadMore : CustomerPickerUiEvent
}
