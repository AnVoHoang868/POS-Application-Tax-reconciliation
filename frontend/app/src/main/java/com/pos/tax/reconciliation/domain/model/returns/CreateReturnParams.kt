package com.pos.tax.reconciliation.domain.model.returns

/** `id` là UUIDv7 sinh một lần khi mở màn hình, giữ nguyên khi thử lại (chống tạo trùng). */
data class CreateReturnParams(
    val id: String,
    val invoiceId: String,
    val lines: List<ReturnLineParams>,
    val refundMethod: RefundMethod,
    val accountId: String,
    val reason: String?
)
