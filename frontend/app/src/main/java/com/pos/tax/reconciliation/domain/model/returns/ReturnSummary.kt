package com.pos.tax.reconciliation.domain.model.returns

data class ReturnSummary(
    val id: String,
    val returnCode: String,
    val invoiceId: String,
    val invoiceCode: String,
    val status: ReturnStatus,
    val totalRefundAmount: Long,
    val refundMethod: RefundMethod,
    val accountId: String,
    val createdBy: String,
    val createdByName: String?,
    val returnTime: String?,
    val reason: String?
)
