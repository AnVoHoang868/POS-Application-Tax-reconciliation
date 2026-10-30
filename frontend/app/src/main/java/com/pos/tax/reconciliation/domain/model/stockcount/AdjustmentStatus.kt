package com.pos.tax.reconciliation.domain.model.stockcount

enum class AdjustmentStatus(val code: String) {
    DRAFT("DRAFT"),
    APPROVED("APPROVED"),
    CANCELLED("CANCELLED");

    companion object {
        fun fromCode(code: String?): AdjustmentStatus =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DRAFT
    }
}
