package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountResponseDto(
    @Json(name = "id") val id: Long,
    @Json(name = "store_id") val storeId: Long,
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "branch") val branch: String? = null,
    @Json(name = "account_holder_name") val accountHolderName: String? = null,
    @Json(name = "initial_balance") val initialBalance: Long = 0L,
    @Json(name = "current_balance") val currentBalance: Long = 0L,
    @Json(name = "currency") val currency: String = "VND",
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "description") val description: String? = null,
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toDomain(): Account = Account(
        id = id,
        storeId = storeId,
        name = name,
        accountType = AccountType.fromString(accountType),
        accountNumber = accountNumber,
        bankName = bankName,
        branch = branch,
        accountHolderName = accountHolderName,
        initialBalance = initialBalance,
        currentBalance = currentBalance,
        currency = currency,
        isDefault = isDefault,
        status = AccountStatus.fromString(status),
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
