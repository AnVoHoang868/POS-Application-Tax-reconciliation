package com.pos.tax.reconciliation.domain.model.account

/**
 * Domain entity representing a cash drawer, bank account, or e-wallet account in the store.
 */
data class Account(
    val id: Long,
    val storeId: Long,
    val name: String,
    val accountType: AccountType,
    val accountNumber: String?,
    val bankName: String?,
    val branch: String?,
    val accountHolderName: String?,
    val initialBalance: Long,
    val currentBalance: Long,
    val currency: String,
    val isDefault: Boolean,
    val status: AccountStatus,
    val description: String?,
    val createdAt: String,
    val updatedAt: String?
)
