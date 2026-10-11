package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.ProductImage
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ProductImageUploadedDto(
    @Json(name = "image_id") val imageId: String,
    @Json(name = "url") val url: String,
    @Json(name = "is_primary") val isPrimary: Boolean = false
) {
    fun toDomain(resolveUrl: (String) -> String) = ProductImage(imageId, resolveUrl(url), isPrimary)
}
