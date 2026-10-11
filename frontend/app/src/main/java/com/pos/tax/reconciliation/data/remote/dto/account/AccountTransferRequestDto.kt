package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountTransferRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "from_account_id") val fromAccountId: String,
    @Json(name = "to_account_id") val toAccountId: String,
    @Json(name = "amount") val amount: Long,
    @Json(name = "note") val note: String? = null
)
