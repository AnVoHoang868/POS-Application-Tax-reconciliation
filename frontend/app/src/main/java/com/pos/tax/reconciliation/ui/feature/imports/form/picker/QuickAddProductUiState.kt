package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.ui.common.FieldError

data class QuickAddProductUiState(
    val name: String = "",
    /** Giá bán, chỉ chữ số. */
    val sellingPrice: String = "",
    val categories: List<Category> = emptyList(),
    val categoryId: String? = null,
    val trackExpiry: Boolean = false,
    val nameError: FieldError? = null,
    val priceError: FieldError? = null,
    val isSaving: Boolean = false
) {
    val canSubmit: Boolean get() = name.isNotBlank() && (sellingPrice.toLongOrNull() ?: 0L) > 0L && !isSaving
}
