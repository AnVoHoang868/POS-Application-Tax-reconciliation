package com.pos.tax.reconciliation.data.remote.dto.product

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /products. Trường null không được gửi (Moshi bỏ qua null). */
@JsonClass(generateAdapter = true)
data class ProductCreateDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "sku") val sku: String? = null,
    @Json(name = "barcode") val barcode: String? = null,
    @Json(name = "name") val name: String,
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "product_type") val productType: String,
    @Json(name = "selling_price") val sellingPrice: Long,
    @Json(name = "purchase_price") val purchasePrice: Long = 0,
    @Json(name = "min_stock_alert") val minStockAlert: Double = 0.0,
    @Json(name = "tax_category_code") val taxCategoryCode: String? = null,
    @Json(name = "track_warranty") val trackWarranty: Boolean = false,
    @Json(name = "warranty_days") val warrantyDays: Int = 0,
    @Json(name = "track_expiry") val trackExpiry: Boolean = false,
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "business_status") val businessStatus: String = "ON_SALE"
)
