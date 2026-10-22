package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.pos.tax.reconciliation.core.network.resolveMediaUrl
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptLine
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ImportReceiptLineDto(
    @Json(name = "line_no") val lineNo: Int = 0,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "quantity") val quantity: Double = 0.0,
    @Json(name = "unit_price") val unitPrice: Long = 0L,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "batch_code") val batchCode: String? = null,
    @Json(name = "expiry_date") val expiryDate: String? = null,
    @Json(name = "image_url") val imageUrl: String? = null
) {
    fun toDomain() = ImportReceiptLine(
        lineNo = lineNo, productId = productId, productName = productName, sku = sku, unit = unit,
        quantity = quantity, unitPrice = unitPrice, amount = amount, batchCode = batchCode, expiryDate = expiryDate,
        imageUrl = resolveMediaUrl(imageUrl)
    )
}
