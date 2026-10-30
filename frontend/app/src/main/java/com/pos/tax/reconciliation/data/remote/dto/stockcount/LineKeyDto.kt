package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LineKeyDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "batch_id") val batchId: String? = null
)
