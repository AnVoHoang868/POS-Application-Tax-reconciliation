package com.pos.tax.reconciliation.domain.model.account

data class AccountDeleteResult(
    val message: String,
    val accountId: Long,
    val status: String
)
