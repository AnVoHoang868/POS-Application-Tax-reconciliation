package com.pos.tax.reconciliation.data.remote.dto.importreceipt

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDebt
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ImportReceiptDebtDto(
    @Json(name = "id") val id: String,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "remain_amount") val remainAmount: Long = 0L,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "status") val status: String = ""
) {
    fun toDomain() = ImportReceiptDebt(id, totalAmount, paidAmount, remainAmount, dueDate, status)
}
