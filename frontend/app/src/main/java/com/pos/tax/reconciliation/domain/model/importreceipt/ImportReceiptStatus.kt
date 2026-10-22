package com.pos.tax.reconciliation.domain.model.importreceipt

enum class ImportReceiptStatus(val code: String) {
    COMPLETED("COMPLETED"),
    CANCELLED("CANCELLED"),
    UNKNOWN("");

    companion object {
        fun fromCode(code: String?): ImportReceiptStatus =
            entries.firstOrNull { it != UNKNOWN && it.code.equals(code, ignoreCase = true) } ?: UNKNOWN
    }
}
