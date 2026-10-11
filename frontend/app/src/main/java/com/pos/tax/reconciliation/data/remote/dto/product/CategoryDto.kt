package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.Category
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CategoryDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String? = null,
    @Json(name = "status") val status: String = "ACTIVE"
) {
    fun toDomain() = Category(id, name, description, status.equals("ACTIVE", ignoreCase = true))
}
