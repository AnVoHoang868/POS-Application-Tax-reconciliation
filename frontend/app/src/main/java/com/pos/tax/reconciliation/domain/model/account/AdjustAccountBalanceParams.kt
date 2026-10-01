package com.pos.tax.reconciliation.domain.model.account

data class AdjustAccountBalanceParams(
    val adjustedBalance: Long,
    val reason: String
)
