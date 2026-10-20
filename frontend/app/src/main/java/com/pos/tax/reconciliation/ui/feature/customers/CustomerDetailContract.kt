package com.pos.tax.reconciliation.ui.feature.customers

import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig

data class CustomerDetailUiState(
    /** sale.create: được sửa khách hàng. */
    val canEdit: Boolean = false,
    /** customer.manage: được xóa khách hàng. */
    val canDelete: Boolean = false,
    val detail: CustomerDetail? = null,
    val loyalty: LoyaltyConfig = LoyaltyConfig.Disabled,
    val invoices: List<CustomerInvoice> = emptyList(),
    val invoicesNextCursor: String? = null,
    val invoicesLoaded: Boolean = false,
    val isLoadingMoreInvoices: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val confirmDelete: Boolean = false,
    val isDeleting: Boolean = false
)

sealed interface CustomerDetailUiEvent {
    data object OnScreenResumed : CustomerDetailUiEvent
    data object OnRetry : CustomerDetailUiEvent
    data object OnLoadMoreInvoices : CustomerDetailUiEvent
    data object OnDeleteClick : CustomerDetailUiEvent
    data object OnConfirmDelete : CustomerDetailUiEvent
    data object OnDismissDialog : CustomerDetailUiEvent
}

sealed interface CustomerDetailUiEffect {
    data class ShowToast(val message: String) : CustomerDetailUiEffect
    data object Deleted : CustomerDetailUiEffect
}
