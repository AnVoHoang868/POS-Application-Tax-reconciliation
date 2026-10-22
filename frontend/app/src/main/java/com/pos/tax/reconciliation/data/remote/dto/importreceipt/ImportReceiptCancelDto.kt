package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ImportReceiptCancelDto(
    @Json(name = "reason") val reason: String
)
