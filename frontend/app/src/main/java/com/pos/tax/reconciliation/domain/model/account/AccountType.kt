package com.pos.tax.reconciliation.domain.model.account

enum class AccountType(val value: String) {
    CASH("CASH"),
    BANK("BANK"),
    E_WALLET("E_WALLET");

    companion object {
        fun fromString(value: String?): AccountType {
            return entries.find { it.value.equals(value, ignoreCase = true) } ?: CASH
        }
    }
}
