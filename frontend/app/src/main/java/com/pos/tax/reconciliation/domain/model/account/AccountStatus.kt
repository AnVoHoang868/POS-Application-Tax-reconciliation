package com.pos.tax.reconciliation.domain.model.account

enum class AccountStatus(val value: String) {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE"),
    CLOSED("CLOSED");

    companion object {
        fun fromString(value: String?): AccountStatus {
            return entries.find { it.value.equals(value, ignoreCase = true) } ?: ACTIVE
        }
    }
}
