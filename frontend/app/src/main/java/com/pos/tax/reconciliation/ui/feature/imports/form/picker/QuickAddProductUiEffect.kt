package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.domain.model.product.Product

sealed interface QuickAddProductUiEffect {
    data class ShowToast(val message: String) : QuickAddProductUiEffect
    /** Tạo xong sản phẩm: đưa thẳng vào bước nhập số lượng và giá. */
    data class Created(val product: Product) : QuickAddProductUiEffect
}
