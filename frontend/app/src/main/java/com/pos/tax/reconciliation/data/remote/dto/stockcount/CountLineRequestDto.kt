package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CountLineRequestDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "batch_id") val batchId: String? = null,
    /** Chuỗi thập phân 3 chữ số ("8.000"). */
    @Json(name = "actual_quantity") val actualQuantity: String,
    @Json(name = "counted_at") val countedAt: String? = null
)
