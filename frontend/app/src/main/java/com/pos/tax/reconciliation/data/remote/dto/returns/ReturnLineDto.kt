package com.pos.tax.reconciliation.data.remote.dto.returns

import com.pos.tax.reconciliation.core.util.toDecimal
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.returns.ReturnLine
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ReturnLineDto(
    @Json(name = "id") val id: String,
    @Json(name = "line_no") val lineNo: Int = 0,
    @Json(name = "line_type") val lineType: String = "NORMAL",
    @Json(name = "invoice_detail_id") val invoiceDetailId: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "batch_id") val batchId: String? = null,
    @Json(name = "quantity") val quantity: String = "0",
    @Json(name = "refund_price") val refundPrice: Long = 0L,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "restock") val restock: Boolean = true,
    @Json(name = "serial") val serial: String? = null,
    @Json(name = "reason") val reason: String? = null
) {
    fun toDomain() = ReturnLine(
        id = id, lineNo = lineNo, lineType = InvoiceLineType.fromCode(lineType), invoiceDetailId = invoiceDetailId,
        productId = productId, productName = productName, sku = sku, batchId = batchId, quantity = quantity.toDecimal(),
        refundPrice = refundPrice, amount = amount, restock = restock, serial = serial, reason = reason
    )
}
