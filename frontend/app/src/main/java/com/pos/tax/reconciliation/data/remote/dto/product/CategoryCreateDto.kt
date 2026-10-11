package com.pos.tax.reconciliation.data.remote.dto.product

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CategoryCreateDto(
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String? = null
)
