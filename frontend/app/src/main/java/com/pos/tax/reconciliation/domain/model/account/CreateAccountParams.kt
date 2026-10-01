package com.pos.tax.reconciliation.domain.model.account

data class CreateAccountParams(
    val name: String,
    val accountType: AccountType = AccountType.CASH,
    val accountNumber: String? = null,
    val bankName: String? = null,
    val branch: String? = null,
    val accountHolderName: String? = null,
    val initialBalance: Long = 0L,
    val currency: String = "VND",
    val isDefault: Boolean = false,
    val description: String? = null
)
