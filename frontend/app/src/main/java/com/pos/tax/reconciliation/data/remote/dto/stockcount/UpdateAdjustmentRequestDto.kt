package com.pos.tax.reconciliation.data.remote.dto.stockcount

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** PATCH /stock-adjustments/{id}: chỉ khi còn DRAFT. */
@JsonClass(generateAdapter = true)
data class UpdateAdjustmentRequestDto(
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "lines") val lines: List<CountLineRequestDto> = emptyList(),
    @Json(name = "remove_lines") val removeLines: List<LineKeyDto> = emptyList()
)
