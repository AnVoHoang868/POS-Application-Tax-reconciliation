package com.pos.tax.reconciliation.data.remote.dto.product

import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ProductDto(
    @Json(name = "id") val id: String,
    @Json(name = "sku") val sku: String = "",
    @Json(name = "barcode") val barcode: String? = null,
    @Json(name = "name") val name: String,
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "product_type") val productType: String = "GOODS",
    @Json(name = "is_inventory_tracked") val isInventoryTracked: Boolean = true,
    @Json(name = "selling_price") val sellingPrice: Long = 0,
    @Json(name = "stock_quantity") val stockQuantity: Double = 0.0,
    @Json(name = "available_quantity") val availableQuantity: Double? = null,
    @Json(name = "min_stock_alert") val minStockAlert: Double = 0.0,
    @Json(name = "tax_category_code") val taxCategoryCode: String = "",
    @Json(name = "track_warranty") val trackWarranty: Boolean = false,
    @Json(name = "warranty_days") val warrantyDays: Int = 0,
    @Json(name = "track_expiry") val trackExpiry: Boolean = false,
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "business_status") val businessStatus: String = "ON_SALE",
    @Json(name = "images") val images: List<ProductImageDto> = emptyList(),
    @Json(name = "components") val components: List<ComboComponentDto> = emptyList(),
    @Json(name = "purchase_price") val purchasePrice: Long? = null,
    @Json(name = "average_cost") val averageCost: Long? = null
) {
    fun toDomain(resolveUrl: (String) -> String) = Product(
        id = id,
        sku = sku,
        barcode = barcode,
        name = name,
        unit = unit,
        productType = ProductType.fromValue(productType),
        isInventoryTracked = isInventoryTracked,
        sellingPrice = sellingPrice,
        stockQuantity = stockQuantity,
        availableQuantity = availableQuantity,
        minStockAlert = minStockAlert,
        taxCategoryCode = taxCategoryCode,
        trackWarranty = trackWarranty,
        warrantyDays = warrantyDays,
        trackExpiry = trackExpiry,
        categoryId = categoryId,
        businessStatus = BusinessStatus.fromValue(businessStatus),
        images = images.map { it.toDomain(resolveUrl) },
        components = components.map { it.toDomain(resolveUrl) },
        purchasePrice = purchasePrice,
        averageCost = averageCost
    )
}
