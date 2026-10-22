package com.pos.tax.reconciliation.data.remote.dto.supplier

import com.pos.tax.reconciliation.domain.model.supplier.SupplierDebtBrief
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class SupplierDebtBriefDto(
    @Json(name = "id") val id: String,
    @Json(name = "import_receipt_id") val importReceiptId: String,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "remain_amount") val remainAmount: Long = 0L,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = SupplierDebtBrief(
        id = id, importReceiptId = importReceiptId, totalAmount = totalAmount, paidAmount = paidAmount,
        remainAmount = remainAmount, dueDate = dueDate, status = status, createdAt = createdAt
    )
}
