package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /import-receipts. Trường null không được gửi. */
@JsonClass(generateAdapter = true)
data class ImportReceiptCreateDto(
    @Json(name = "id") val id: String,
    @Json(name = "supplier_id") val supplierId: String,
    @Json(name = "import_time") val importTime: String? = null,
    @Json(name = "lines") val lines: List<ImportReceiptLineCreateDto>,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "account_id") val accountId: String? = null,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "note") val note: String? = null
)
