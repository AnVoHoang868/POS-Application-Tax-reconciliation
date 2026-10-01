package com.pos.tax.reconciliation.data.remote.dto.account

import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountDeleteResponseDto(
    @Json(name = "message") val message: String,
    @Json(name = "account_id") val accountId: Long,
    @Json(name = "status") val status: String
) {
    fun toDomain(): AccountDeleteResult = AccountDeleteResult(
        message = message,
        accountId = accountId,
        status = status
    )
}
