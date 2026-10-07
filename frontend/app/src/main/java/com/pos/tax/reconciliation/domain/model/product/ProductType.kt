package com.pos.tax.reconciliation.domain.model.product

enum class ProductType(val value: String) {
    GOODS("GOODS"),
    SERVICE("SERVICE"),
    COMBO("COMBO");

    companion object {
        fun fromValue(value: String?): ProductType =
            entries.firstOrNull { it.value.equals(value, ignoreCase = true) } ?: GOODS
    }
}
