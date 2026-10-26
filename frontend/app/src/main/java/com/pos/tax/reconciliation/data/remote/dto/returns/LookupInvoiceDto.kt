package com.pos.tax.reconciliation.data.remote.dto.returns

import com.pos.tax.reconciliation.domain.model.returns.InvoiceReturnState
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LookupInvoiceDto(
    @Json(name = "invoice_id") val invoiceId: String,
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "return_status") val returnStatus: String = "NONE",
    @Json(name = "customer_id") val customerId: String? = null,
    @Json(name = "customer_name") val customerName: String? = null,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "full_return_required") val fullReturnRequired: Boolean = false,
    @Json(name = "has_pending_return") val hasPendingReturn: Boolean = false,
    @Json(name = "lines") val lines: List<LookupLineDto> = emptyList()
) {
    fun toDomain() = ReturnableInvoice(
        invoiceId = invoiceId, invoiceCode = invoiceCode, returnState = InvoiceReturnState.fromCode(returnStatus),
        customerId = customerId, customerName = customerName, paymentAmount = paymentAmount,
        completedAt = completedAt, fullReturnRequired = fullReturnRequired, hasPendingReturn = hasPendingReturn,
        lines = lines.map { it.toDomain() }
    )
}
