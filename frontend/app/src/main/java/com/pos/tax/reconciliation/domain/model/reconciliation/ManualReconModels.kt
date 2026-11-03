package com.pos.tax.reconciliation.domain.model.reconciliation

/** Khoản thanh toán xác nhận thủ công quá hạn mà chưa thấy tiền về (m10-spec 5.8, 7.6.8). Chỉ đọc. */
data class UnverifiedPayment(
    val paymentId: String,
    val invoiceId: String,
    val invoiceCode: String,
    val transferCode: String?,
    val paymentAmount: Long,
    val accountId: String,
    val accountName: String,
    val confirmedAtIso: String?,
    val confirmedByName: String?,
    val overdueHours: Int
)

/** Một trang khoản quá hạn; [graceHours] là `manual_confirm_review_hours` hiện hành do máy chủ trả. */
data class UnverifiedPage(val graceHours: Int, val items: List<UnverifiedPayment>, val nextCursor: String?)

/** Chiều của giao dịch nhập tay. */
enum class ManualTxnType(val code: String) {
    CREDIT("CREDIT"),
    DEBIT("DEBIT")
}

/**
 * Tham số nhập tay một giao dịch ngân hàng (m10-spec 7.6.2). [id] do máy khách sinh (UUIDv7) và giữ nguyên khi gửi lại.
 * [transactionTimeIso] có offset +07:00. [counterpartyAccount] chỉ chữ số, gửi đi rồi bỏ: máy chủ che 4 số cuối.
 */
data class ManualTxnParams(
    val id: String,
    val accountId: String,
    val transactionTimeIso: String,
    val amount: Long,
    val type: ManualTxnType,
    val description: String?,
    val sourceTransactionId: String?,
    val counterpartyName: String?,
    val counterpartyAccount: String?
)

/** Kết quả khớp ngay do máy chủ trả (null với tiền ra). */
data class ManualReconBrief(
    val id: String,
    val result: ReconResult,
    val discrepancyReason: String?,
    val status: ProcessingStatus
) {
    /** Cần người xử lý tiếp ở S3: chưa khớp, thiếu hoặc thừa và chưa xử lý. */
    val needsAction: Boolean
        get() = status == ProcessingStatus.UNHANDLED &&
            (result == ReconResult.UNMATCHED || result == ReconResult.UNDERPAID || result == ReconResult.OVERPAID)

    /** Có khoản thanh toán đã được khớp (đã khớp, đối chiếu thủ công, thừa tiền): có thể tra hóa đơn ở chi tiết. */
    val hasPayment: Boolean
        get() = result == ReconResult.MATCHED || result == ReconResult.MANUAL_CONFIRMED ||
            result == ReconResult.OVERPAID || result == ReconResult.UNDERPAID
}

/**
 * Giao dịch vừa nhập tay. [replayed] true: gửi lại cùng id và cùng nội dung nên máy chủ trả bản đã ghi trước đó.
 * Chỉ giữ số tiền, tên tài khoản nhận; không có số tài khoản đối tác (đầy đủ hay đã che).
 */
data class ManualTxnResult(
    val id: String,
    val accountName: String,
    val amount: Long,
    val type: ManualTxnType,
    val transactionTimeIso: String?,
    val replayed: Boolean,
    val reconciliation: ManualReconBrief?
)
