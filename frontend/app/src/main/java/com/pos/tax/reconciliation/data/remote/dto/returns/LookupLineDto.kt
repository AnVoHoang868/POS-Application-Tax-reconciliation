package com.pos.tax.reconciliation.data.remote.dto.returns

import com.pos.tax.reconciliation.core.util.toDecimal
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.returns.ReturnableLine
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LookupLineDto(
    @Json(name = "invoice_detail_id") val invoiceDetailId: String,
    @Json(name = "line_type") val lineType: String = "NORMAL",
    @Json(name = "parent_id") val parentId: String? = null,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "batch_id") val batchId: String? = null,
    @Json(name = "quantity") val quantity: String = "0",
    @Json(name = "returned_quantity") val returnedQuantity: String = "0",
    @Json(name = "returnable_quantity") val returnableQuantity: String = "0",
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "serial") val serial: String? = null
) {
    fun toDomain() = ReturnableLine(
        invoiceDetailId = invoiceDetailId, lineType = InvoiceLineType.fromCode(lineType), parentId = parentId,
        productId = productId, productName = productName, sku = sku, batchId = batchId,
        quantity = quantity.toDecimal(), returnedQuantity = returnedQuantity.toDecimal(),
        returnableQuantity = returnableQuantity.toDecimal(), amount = amount, serial = serial
    )
}
