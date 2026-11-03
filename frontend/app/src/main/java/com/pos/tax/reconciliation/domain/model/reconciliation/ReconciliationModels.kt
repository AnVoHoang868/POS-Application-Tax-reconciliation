package com.pos.tax.reconciliation.domain.model.reconciliation

/** Kết quả đối soát của một giao dịch tiền vào (m10-spec 5.4). Mã lạ thì [UNKNOWN] để giao diện không vỡ khi backend thêm giá trị. */
enum class ReconResult(val code: String) {
    MATCHED("MATCHED"),
    MANUAL_CONFIRMED("MANUAL_CONFIRMED"),
    UNDERPAID("UNDERPAID"),
    OVERPAID("OVERPAID"),
    UNMATCHED("UNMATCHED"),
    DUPLICATE("DUPLICATE"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): ReconResult =
            entries.firstOrNull { it != UNKNOWN && it.code.equals(code?.trim(), ignoreCase = true) } ?: UNKNOWN
    }
}

/** Trạng thái xử lý của kết quả đối soát (backend: UNHANDLED, RESOLVED, IGNORED). */
enum class ProcessingStatus(val code: String) {
    UNHANDLED("UNHANDLED"),
    RESOLVED("RESOLVED"),
    IGNORED("IGNORED"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromCode(code: String?): ProcessingStatus =
            entries.firstOrNull { it != UNKNOWN && it.code.equals(code?.trim(), ignoreCase = true) } ?: UNKNOWN
    }
}

/** Hành động xử lý sai lệch (m10-spec 5.5). Mã lạ trả null: giao diện không dựng nút cho hành động chưa biết. */
enum class ResolveAction(val code: String) {
    MATCH_TO_PAYMENT("MATCH_TO_PAYMENT"),
    RECORD_OTHER_INCOME("RECORD_OTHER_INCOME"),
    REFUND_CUSTOMER("REFUND_CUSTOMER"),
    COLLECT_REMAINDER("COLLECT_REMAINDER"),
    IGNORE("IGNORE");

    companion object {
        fun fromCode(code: String?): ResolveAction? =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

/** Số giao dịch mới theo kết quả (`results` khi ghi, `expected_results` khi xem trước, `counts_by_result` ở tổng quan). */
data class ResultCounts(
    val matched: Int = 0,
    val manualConfirmed: Int = 0,
    val underpaid: Int = 0,
    val overpaid: Int = 0,
    val unmatched: Int = 0
) {
    /** Cần người xử lý: thiếu, thừa, chưa khớp. */
    val needAction: Int get() = underpaid + overpaid + unmatched
    val total: Int get() = matched + manualConfirmed + underpaid + overpaid + unmatched
}

/** Giao dịch ngân hàng rút gọn (danh sách). [counterpartyAccountMasked] là chuỗi đã che do máy chủ trả, không tự ghép. */
data class BankTxnBrief(
    val id: String,
    val accountId: String,
    val accountName: String,
    val transactionTimeIso: String,
    val amount: Long,
    val description: String?,
    val counterpartyName: String?,
    val counterpartyAccountMasked: String?
)

/** Giao dịch ngân hàng đầy đủ (chi tiết). */
data class BankTxnFull(
    val brief: BankTxnBrief,
    val provider: String?,
    val importedAtIso: String?,
    val balanceAfter: Long?,
    val transactionType: String?,
    val dataSource: String?
) {
    val isManualEntry: Boolean get() = dataSource?.contains("MANUAL", ignoreCase = true) == true
}

/** Một dòng của danh sách kết quả đối soát. */
data class ReconListItem(
    val id: String,
    val result: ReconResult,
    val discrepancyReason: String?,
    val status: ProcessingStatus,
    val resolutionAction: ResolveAction?,
    val paymentId: String?,
    val expectedAmount: Long,
    val actualAmount: Long,
    val differenceAmount: Long,
    val txn: BankTxnBrief
) {
    val isUnderOrOver: Boolean get() = result == ReconResult.UNDERPAID || result == ReconResult.OVERPAID
}

data class ReconPage(val items: List<ReconListItem>, val nextCursor: String?)

/** Bộ lọc danh sách: rỗng nghĩa là không lọc. [fromIso], [toIso] dạng yyyy-MM-dd theo giờ Việt Nam. */
data class ReconFilter(
    val results: Set<ReconResult> = emptySet(),
    val statuses: Set<ProcessingStatus> = emptySet(),
    val fromIso: String? = null,
    val toIso: String? = null
)

data class RelatedPayment(
    val paymentId: String,
    val invoiceId: String,
    val invoiceCode: String,
    val invoiceStatus: String?,
    val transferCode: String?,
    val paymentAmount: Long,
    val paymentStatus: String?
)

data class PaymentSuggestion(
    val paymentId: String,
    val invoiceId: String,
    val invoiceCode: String,
    val transferCode: String?,
    val paymentAmount: Long,
    val createdAtIso: String?,
    val sameAmount: Boolean,
    val differenceBp: Int
)

data class ResolutionInfo(
    val action: ResolveAction?,
    val note: String,
    val processedAtIso: String?,
    val processedByName: String?
)

/** Chi tiết một kết quả đối soát. Nút hành động chỉ dựng theo [allowedActions] do máy chủ trả (m10-spec 7.6.4). */
data class ReconDetail(
    val id: String,
    val result: ReconResult,
    val discrepancyReason: String?,
    val status: ProcessingStatus,
    val reconciliationTimeIso: String?,
    val expectedAmount: Long,
    val actualAmount: Long,
    val differenceAmount: Long,
    val txn: BankTxnFull,
    val relatedPayment: RelatedPayment?,
    val suggestions: List<PaymentSuggestion>,
    val allowedActions: List<ResolveAction>,
    val resolution: ResolutionInfo?
) {
    val isHandled: Boolean get() = status != ProcessingStatus.UNHANDLED
}

/** Tham số xử lý. [paymentId] chỉ cho MATCH_TO_PAYMENT, [categoryId] chỉ cho RECORD_OTHER_INCOME (backend cấm trường thừa). */
data class ResolveParams(
    val action: ResolveAction,
    val paymentId: String?,
    val categoryId: String?,
    val note: String
)

data class DashboardAccount(
    val accountId: String,
    val accountName: String,
    val accountStatus: String?,
    val lastImportAtIso: String?,
    val importOverdue: Boolean,
    val bookBalance: Long,
    val statementBalance: Long?,
    val statementBalanceAtIso: String?,
    val difference: Long?
)

data class ReconDashboard(
    val counts: ResultCounts,
    val unhandledCount: Int,
    val pendingCount: Int,
    val pendingAmount: Long,
    val unverifiedCount: Int,
    val graceHours: Int,
    val importWarningDays: Int,
    val accounts: List<DashboardAccount>
) {
    /** Chưa có dữ liệu đối soát nào và chưa nhập sao kê nào (trạng thái rỗng của tổng quan). */
    val isEmpty: Boolean
        get() = counts.total == 0 && unhandledCount == 0 && accounts.none { it.lastImportAtIso != null }
}
