package com.pos.tax.reconciliation.data.remote.dto.catalog

import com.pos.tax.reconciliation.core.network.resolveMediaUrl
import com.pos.tax.reconciliation.core.util.toSearchKey
import com.pos.tax.reconciliation.data.local.room.ProductCacheEntity
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CatalogSyncDto(
    @Json(name = "products") val products: List<CatalogProductDto> = emptyList(),
    @Json(name = "deleted_product_ids") val deletedProductIds: List<String> = emptyList(),
    @Json(name = "server_time") val serverTime: String
)

@JsonClass(generateAdapter = true)
data class CatalogProductDto(
    @Json(name = "id") val id: String,
    @Json(name = "sku") val sku: String = "",
    @Json(name = "barcode") val barcode: String? = null,
    @Json(name = "name") val name: String,
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "product_type") val productType: String = "GOODS",
    @Json(name = "selling_price") val sellingPrice: Long = 0,
    @Json(name = "track_warranty") val trackWarranty: Boolean = false,
    @Json(name = "warranty_days") val warrantyDays: Int = 0,
    @Json(name = "track_expiry") val trackExpiry: Boolean = false,
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "business_status") val businessStatus: String = "ON_SALE",
    @Json(name = "image_url") val imageUrl: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toEntity(storeId: String) = ProductCacheEntity(
        productId = id,
        storeId = storeId,
        sku = sku,
        barcode = barcode?.takeIf { it.isNotBlank() },
        name = name,
        searchKey = "$name $sku".toSearchKey(),
        unit = unit,
        productType = productType,
        sellingPrice = sellingPrice,
        trackWarranty = trackWarranty,
        warrantyDays = warrantyDays,
        trackExpiry = trackExpiry,
        categoryId = categoryId,
        imageUrl = resolveMediaUrl(imageUrl),
        businessStatus = businessStatus,
        updatedAt = updatedAt
    )
}
