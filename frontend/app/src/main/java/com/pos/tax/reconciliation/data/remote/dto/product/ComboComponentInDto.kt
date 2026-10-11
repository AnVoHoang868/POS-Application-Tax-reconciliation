package com.pos.tax.reconciliation.data.remote.dto.product

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ComboComponentInDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "quantity") val quantity: Double
)
