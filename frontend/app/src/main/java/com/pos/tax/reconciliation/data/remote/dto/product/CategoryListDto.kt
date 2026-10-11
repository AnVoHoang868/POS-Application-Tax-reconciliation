package com.pos.tax.reconciliation.data.remote.dto.product

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CategoryListDto(
    @Json(name = "items") val items: List<CategoryDto> = emptyList(),
    @Json(name = "total") val total: Int = 0
)
