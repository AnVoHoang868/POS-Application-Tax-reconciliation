package com.pos.tax.reconciliation.data.remote.dto.supplier

import com.pos.tax.reconciliation.domain.model.supplier.SupplierReceiptBrief
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class SupplierReceiptBriefDto(
    @Json(name = "id") val id: String,
    @Json(name = "receipt_code") val receiptCode: String,
    @Json(name = "import_time") val importTime: String? = null,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "debt_amount") val debtAmount: Long = 0L,
    @Json(name = "debt_remain_amount") val debtRemainAmount: Long = 0L,
    @Json(name = "status") val status: String = ""
) {
    fun toDomain() = SupplierReceiptBrief(
        id = id, receiptCode = receiptCode, importTime = importTime, totalAmount = totalAmount,
        paidAmount = paidAmount, debtAmount = debtAmount, debtRemainAmount = debtRemainAmount, status = status
    )
}
