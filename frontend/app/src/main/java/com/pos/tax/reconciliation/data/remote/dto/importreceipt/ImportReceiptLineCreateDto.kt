package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ImportReceiptLineCreateDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "quantity") val quantity: Double,
    @Json(name = "unit_price") val unitPrice: Long,
    @Json(name = "batch_code") val batchCode: String? = null,
    @Json(name = "expiry_date") val expiryDate: String? = null
)
