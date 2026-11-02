package com.pos.tax.reconciliation.data.remote.dto.returns

import com.pos.tax.reconciliation.domain.model.returns.RefundMethod
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Phiếu trả đầy đủ (POST /returns, GET /returns/{id}, approve, reject). */
@JsonClass(generateAdapter = true)
data class ReturnDto(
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
    @Json(name = "reason") val reason: String? = null,
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "customer_id") val customerId: String? = null,
    @Json(name = "approved_by") val approvedBy: String? = null,
    @Json(name = "approved_at") val approvedAt: String? = null,
    @Json(name = "rejected_by") val rejectedBy: String? = null,
    @Json(name = "rejected_at") val rejectedAt: String? = null,
    @Json(name = "reject_reason") val rejectReason: String? = null,
    @Json(name = "loyalty_points_reversed") val loyaltyPointsReversed: Int = 0,
    @Json(name = "loyalty_points_restored") val loyaltyPointsRestored: Int = 0,
    @Json(name = "lines") val lines: List<ReturnLineDto> = emptyList()
) {
    fun toDomain() = ReturnOrder(
        summary = ReturnSummary(
            id = id, returnCode = returnCode, invoiceId = invoiceId, invoiceCode = invoiceCode,
            status = ReturnStatus.fromCode(status), totalRefundAmount = totalRefundAmount,
            refundMethod = RefundMethod.fromCode(refundMethod), accountId = accountId, createdBy = createdBy,
            createdByName = createdByName, returnTime = returnTime, reason = reason
        ),
        accountName = accountName, customerId = customerId, approvedBy = approvedBy, approvedAt = approvedAt,
        rejectedBy = rejectedBy, rejectedAt = rejectedAt, rejectReason = rejectReason,
        loyaltyPointsReversed = loyaltyPointsReversed, loyaltyPointsRestored = loyaltyPointsRestored,
        lines = lines.map { it.toDomain() }
    )
}
