package com.pos.tax.reconciliation.data.remote.dto.product

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ComboUpdateDto(
    @Json(name = "components") val components: List<ComboComponentInDto>
)
