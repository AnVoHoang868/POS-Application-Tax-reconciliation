package com.pos.tax.reconciliation.data.remote.dto.returns

import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ReturnSummaryDto(
    @Json(name = "id") val id: String,
    @Json(name = "return_code") val returnCode: String = "",
    @Json(name = "invoice_id") val invoiceId: String,
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "status") val status: String = "COMPLETED",
    @Json(name = "total_refund_amount") val totalRefundAmount: Long = 0L,
    @Json(name = "refund_method") val refundMethod: String = "CASH",
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "created_by") val createdBy: String = "",
    @Json(name = "created_by_name") val createdByName: String? = null,
    @Json(name = "return_time") val returnTime: String? = null,
    @Json(name = "reason") val reason: String? = null
) {
    fun toDomain() = ReturnSummary(
        id = id, returnCode = returnCode, invoiceId = invoiceId, invoiceCode = invoiceCode,
        status = ReturnStatus.fromCode(status), totalRefundAmount = totalRefundAmount,
        refundMethod = RefundMethod.fromCode(refundMethod), accountId = accountId, createdBy = createdBy,
        createdByName = createdByName, returnTime = returnTime, reason = reason
    )
}
