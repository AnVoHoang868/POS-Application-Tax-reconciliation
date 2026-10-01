package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountAdjustBalanceRequestDto(
    @Json(name = "adjusted_balance") val adjustedBalance: Long,
    @Json(name = "reason") val reason: String
)
