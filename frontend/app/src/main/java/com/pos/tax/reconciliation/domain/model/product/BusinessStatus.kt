package com.pos.tax.reconciliation.domain.model.product

enum class BusinessStatus(val value: String) {
    ON_SALE("ON_SALE"),
    STOP_SELLING("STOP_SELLING");

    companion object {
        fun fromValue(value: String?): BusinessStatus =
            entries.firstOrNull { it.value.equals(value, ignoreCase = true) } ?: ON_SALE
    }
}
