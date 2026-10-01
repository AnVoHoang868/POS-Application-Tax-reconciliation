package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountCreateRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "branch") val branch: String? = null,
    @Json(name = "account_holder_name") val accountHolderName: String? = null,
    @Json(name = "initial_balance") val initialBalance: Long = 0L,
    @Json(name = "currency") val currency: String = "VND",
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "description") val description: String? = null
)
