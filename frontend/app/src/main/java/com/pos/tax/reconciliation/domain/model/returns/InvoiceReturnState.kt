package com.pos.tax.reconciliation.domain.model.returns

/** Tình trạng trả hàng của hóa đơn gốc. */
enum class InvoiceReturnState(val code: String) {
    NONE("NONE"),
    PARTIAL("PARTIAL"),
    FULL("FULL");

    companion object {
        fun fromCode(code: String?): InvoiceReturnState =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: NONE
    }
}
