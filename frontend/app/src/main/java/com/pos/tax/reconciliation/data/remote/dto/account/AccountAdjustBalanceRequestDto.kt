package com.pos.tax.reconciliation.data.remote.dto.account

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** [id] do client sinh (UUIDv7) để gửi lại cùng yêu cầu không bị ghi hai lần. */
@JsonClass(generateAdapter = true)
data class AccountAdjustBalanceRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "actual_balance") val actualBalance: Long,
    @Json(name = "reason") val reason: String
)
