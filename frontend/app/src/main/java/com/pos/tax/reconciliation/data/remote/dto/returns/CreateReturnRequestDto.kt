package com.pos.tax.reconciliation.data.remote.dto.returns

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /returns. Trường null không được gửi. */
@JsonClass(generateAdapter = true)
data class CreateReturnRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_id") val invoiceId: String,
    @Json(name = "lines") val lines: List<ReturnLineRequestDto>,
    @Json(name = "refund_method") val refundMethod: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "reason") val reason: String? = null
)
