package com.pos.tax.reconciliation.ui.feature.products.detail

import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.StockMovement

data class ProductDetailUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val product: Product? = null,
    val canWrite: Boolean = false,
    val batches: List<InventoryBatch> = emptyList(),
    val movements: List<StockMovement> = emptyList(),
    val movementsCursor: String? = null,
    val isLoadingMovements: Boolean = false,
    val confirmDelete: Boolean = false,
    val isDeleting: Boolean = false
)

sealed interface ProductDetailUiEvent {
    data object OnScreenResumed : ProductDetailUiEvent
    data object OnRetry : ProductDetailUiEvent
    data object OnLoadMoreMovements : ProductDetailUiEvent
    data object OnDeleteClick : ProductDetailUiEvent
    data object OnConfirmDelete : ProductDetailUiEvent
    data object OnDismissDialog : ProductDetailUiEvent
}

sealed interface ProductDetailUiEffect {
    data class ShowToast(val message: String) : ProductDetailUiEffect
    data object Deleted : ProductDetailUiEffect
}
