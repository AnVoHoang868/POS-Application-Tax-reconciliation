package com.pos.tax.reconciliation.data.remote.dto.returns

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ReturnLineRequestDto(
    @Json(name = "invoice_detail_id") val invoiceDetailId: String,
    /** Chuỗi thập phân 3 chữ số ("1.000"). */
    @Json(name = "quantity") val quantity: String,
    @Json(name = "serial") val serial: String? = null,
    @Json(name = "restock") val restock: Boolean,
    @Json(name = "reason") val reason: String? = null
)
