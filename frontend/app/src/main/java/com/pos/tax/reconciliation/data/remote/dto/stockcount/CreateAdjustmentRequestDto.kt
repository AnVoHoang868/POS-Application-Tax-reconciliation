package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /stock-adjustments. */
@JsonClass(generateAdapter = true)
data class CreateAdjustmentRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "adjustment_type") val adjustmentType: String,
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "lines") val lines: List<CountLineRequestDto>
)
