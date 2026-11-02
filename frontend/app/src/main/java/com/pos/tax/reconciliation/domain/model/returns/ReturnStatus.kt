package com.pos.tax.reconciliation.domain.model.returns

/** Trạng thái phiếu trả hàng (M8). */
enum class ReturnStatus(val code: String) {
    PENDING_APPROVAL("PENDING_APPROVAL"),
    COMPLETED("COMPLETED"),
    REJECTED("REJECTED");

    companion object {
        fun fromCode(code: String?): ReturnStatus =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: COMPLETED
    }
}
