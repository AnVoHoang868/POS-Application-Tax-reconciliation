package com.pos.tax.reconciliation.ui.feature.products

import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductType

data class ProductsUiState(
    val filter: ProductFilter = ProductFilter(),
    val categories: List<Category> = emptyList(),
    val products: List<Product> = emptyList(),
    val total: Long? = null,
    val nextCursor: String? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null,
    val canWrite: Boolean = false
) {
    val hasActiveFilter: Boolean
        get() = filter.query.isNotBlank() || filter.categoryId != null || filter.productType != null ||
            filter.lowStock || filter.nearExpiry
}

sealed interface ProductsUiEvent {
    data object OnScreenResumed : ProductsUiEvent
    data object OnRefresh : ProductsUiEvent
    data class OnQueryChanged(val value: String) : ProductsUiEvent
    data class OnCategorySelected(val categoryId: String?) : ProductsUiEvent
    data class OnTypeSelected(val type: ProductType?) : ProductsUiEvent
    data object OnToggleLowStock : ProductsUiEvent
    data object OnToggleNearExpiry : ProductsUiEvent
    data object OnClearFilters : ProductsUiEvent
    data object OnLoadMore : ProductsUiEvent
}

sealed interface ProductsUiEffect {
    data class ShowToast(val message: String) : ProductsUiEffect
}
