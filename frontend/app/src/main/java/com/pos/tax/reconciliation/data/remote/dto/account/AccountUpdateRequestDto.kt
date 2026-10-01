package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountUpdateRequestDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "branch") val branch: String? = null,
    @Json(name = "account_holder_name") val accountHolderName: String? = null,
    @Json(name = "is_default") val isDefault: Boolean? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "description") val description: String? = null
)
