package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.ComboComponent
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ComboComponentDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "sku") val sku: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "product_type") val productType: String = "GOODS",
    @Json(name = "quantity") val quantity: Double = 0.0,
    @Json(name = "image_url") val imageUrl: String? = null
) {
    fun toDomain(resolveUrl: (String) -> String) =
        ComboComponent(productId, sku, name, ProductType.fromValue(productType), quantity, imageUrl?.let(resolveUrl))
}
