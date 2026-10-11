package com.pos.tax.reconciliation.domain.model.account

data class UpdateAccountParams(
    val name: String? = null,
    val bankCode: String? = null,
    val bankName: String? = null,
    val accountNumber: String? = null,
    val accountHolderName: String? = null,
    val branch: String? = null,
    val isDefault: Boolean? = null,
    val allowNegative: Boolean? = null,
    val status: AccountStatus? = null
)
