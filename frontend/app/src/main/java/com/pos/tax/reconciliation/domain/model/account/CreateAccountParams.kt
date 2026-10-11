package com.pos.tax.reconciliation.domain.model.account

data class CreateAccountParams(
    val name: String,
    val accountType: AccountType = AccountType.CASH,
    val bankCode: String? = null,
    val bankName: String? = null,
    val accountNumber: String? = null,
    val accountHolderName: String? = null,
    val branch: String? = null,
    val initialBalance: Long = 0L,
    val isDefault: Boolean = false,
    val allowNegative: Boolean = false
)
