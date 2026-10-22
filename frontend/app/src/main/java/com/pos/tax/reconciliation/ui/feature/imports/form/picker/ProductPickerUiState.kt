package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.domain.model.product.Product

data class ProductPickerUiState(
    val query: String = "",
    val products: List<Product> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null
)
