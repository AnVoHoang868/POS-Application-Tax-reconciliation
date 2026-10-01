package com.pos.tax.reconciliation.domain.model.account

/**
 * Domain entity representing consolidated cashbook and bank account balances across the store.
 */
data class AccountSummary(
    val totalBalance: Long,
    val cashBalance: Long,
    val bankBalance: Long,
    val eWalletBalance: Long,
    val totalAccounts: Int,
    val accounts: List<Account>
)
