package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountCreateRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String,
    @Json(name = "opening_balance") val openingBalance: Long = 0L,
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "allow_negative") val allowNegative: Boolean = false,
    @Json(name = "bank_code") val bankCode: String? = null,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "account_holder") val accountHolder: String? = null,
    @Json(name = "branch") val branch: String? = null
)
