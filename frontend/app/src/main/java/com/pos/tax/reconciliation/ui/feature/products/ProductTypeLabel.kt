package com.pos.tax.reconciliation.ui.feature.products

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.ProductType

@StringRes
fun ProductType.labelRes(): Int = when (this) {
    ProductType.GOODS -> R.string.m2_type_goods
    ProductType.SERVICE -> R.string.m2_type_service
    ProductType.COMBO -> R.string.m2_type_combo
}
