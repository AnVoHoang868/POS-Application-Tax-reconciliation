package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountResponseDto(
    @Json(name = "id") val id: String,
    @Json(name = "store_id") val storeId: String,
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String,
    @Json(name = "bank_code") val bankCode: String? = null,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "account_holder") val accountHolder: String? = null,
    @Json(name = "branch") val branch: String? = null,
    @Json(name = "opening_balance") val openingBalance: Long = 0L,
    @Json(name = "current_balance") val currentBalance: Long = 0L,
    @Json(name = "allow_negative") val allowNegative: Boolean = false,
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "currency") val currency: String = "VND",
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "updated_at") val updatedAt: String? = null,
    @Json(name = "closed_at") val closedAt: String? = null
) {
    fun toDomain(): Account = Account(
        id = id,
        storeId = storeId,
        name = name,
        accountType = AccountType.fromString(accountType),
        bankCode = bankCode,
        bankName = bankName,
        accountNumber = accountNumber,
        accountHolderName = accountHolder,
        branch = branch,
        initialBalance = openingBalance,
        currentBalance = currentBalance,
        allowNegative = allowNegative,
        currency = currency,
        isDefault = isDefault,
        status = AccountStatus.fromString(status),
        createdAt = createdAt,
        updatedAt = updatedAt,
        closedAt = closedAt
    )
}
