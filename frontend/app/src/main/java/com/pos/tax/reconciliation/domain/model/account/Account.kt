package com.pos.tax.reconciliation.domain.model.account

/** Két tiền, tài khoản ngân hàng hoặc ví điện tử của cửa hàng. Id là UUID dạng chuỗi. */
data class Account(
    val id: String,
    val storeId: String,
    val name: String,
    val accountType: AccountType,
    val bankCode: String? = null,
    val bankName: String?,
    val accountNumber: String?,
    val accountHolderName: String?,
    val branch: String?,
    val initialBalance: Long,
    val currentBalance: Long,
    val allowNegative: Boolean = false,
    val currency: String,
    val isDefault: Boolean,
    val status: AccountStatus,
    val createdAt: String,
    val updatedAt: String?,
    val closedAt: String? = null
)
