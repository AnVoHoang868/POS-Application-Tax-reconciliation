package com.pos.tax.reconciliation.domain.model.returns

/** Hình thức hoàn tiền. Chuyển khoản chỉ ghi nhận, việc chuyển tiền thật làm ngoài hệ thống (BR-RET-03). */
enum class RefundMethod(val code: String) {
    CASH("CASH"),
    BANK_TRANSFER("BANK_TRANSFER");

    /** Loại tài khoản chi tiền hoàn hợp lệ cho hình thức này (khớp máy chủ). */
    fun acceptsAccountType(accountType: String): Boolean = when (this) {
        CASH -> accountType == "CASH"
        BANK_TRANSFER -> accountType == "BANK" || accountType == "E_WALLET"
    }

    companion object {
        fun fromCode(code: String?): RefundMethod =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: CASH
    }
}
