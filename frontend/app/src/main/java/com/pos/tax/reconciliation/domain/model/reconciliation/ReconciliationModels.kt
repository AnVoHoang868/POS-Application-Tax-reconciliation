package com.pos.tax.reconciliation.domain.model.reconciliation

/** Kết quả đối soát của một khoản tiền vào (backend `ReconciliationResult`). */
enum class ReconResult(val code: String) {
    MATCHED("MATCHED"),
    MANUAL_CONFIRMED("MANUAL_CONFIRMED"),
    UNDERPAID("UNDERPAID"),
    OVERPAID("OVERPAID"),
    UNMATCHED("UNMATCHED");

    companion object {
        fun fromCode(code: String?): ReconResult? = entries.firstOrNull { it.code == code }
    }
}

enum class ProcessingStatus(val code: String) {
    UNHANDLED("UNHANDLED"),
    RESOLVED("RESOLVED");

    companion object {
        fun fromCode(code: String?): ProcessingStatus = entries.firstOrNull { it.code == code } ?: RESOLVED
    }
}

/** Hành động xử lý sai lệch (backend `ResolutionAction`). */
enum class ResolutionAction(val code: String) {
    MATCH_TO_PAYMENT("MATCH_TO_PAYMENT"),
    RECORD_OTHER_INCOME("RECORD_OTHER_INCOME"),
    REFUND_CUSTOMER("REFUND_CUSTOMER"),
    COLLECT_REMAINDER("COLLECT_REMAINDER"),
    CLASSIFY_NON_REVENUE("CLASSIFY_NON_REVENUE");

    companion object {
        fun fromCode(code: String?): ResolutionAction? = entries.firstOrNull { it.code == code }
    }
}

enum class NonRevenueReason(val code: String) {
    OWNER_CAPITAL("OWNER_CAPITAL"),
    LOAN("LOAN"),
    INTERNAL_TRANSFER("INTERNAL_TRANSFER"),
    SUPPLIER_REFUND("SUPPLIER_REFUND"),
    ALREADY_RECORDED("ALREADY_RECORDED"),
    OTHER("OTHER");

    companion object {
        fun fromCode(code: String?): NonRevenueReason? = entries.firstOrNull { it.code == code }
    }
}

data class ResultCount(val result: ReconResult, val status: ProcessingStatus, val count: Int, val amount: Long)

/** So sánh số dư sổ sách với số dư in trên sao kê mới nhất của một tài khoản ngân hàng. */
data class AccountBalanceCheck(
    val accountId: String,
    val accountName: String,
    val bookBalance: Long,
    val statementBalance: Long?,
    val statementTime: String?,
    /** Sao kê trừ sổ sách; null khi chưa có sao kê. */
    val difference: Long?,
    val lastImportedAt: String?
)

data class ReconDashboard(
    val counts: List<ResultCount>,
    val pendingCount: Int,
    val pendingAmount: Long,
    val unverifiedPaymentCount: Int,
    val accounts: List<AccountBalanceCheck>
) {
    /** Tổng số khoản có kết quả thuộc [results] (mọi trạng thái xử lý). */
    fun countOf(vararg results: ReconResult): Int = counts.filter { it.result in results }.sumOf { it.count }

    /** Tài khoản có chênh lệch khác 0 (cần cảnh báo). */
    val mismatchedAccounts: List<AccountBalanceCheck> get() = accounts.filter { (it.difference ?: 0L) != 0L }
}

data class Reconciliation(
    val id: String,
    val result: ReconResult?,
    val status: ProcessingStatus,
    val expectedAmount: Long,
    val actualAmount: Long,
    val differenceAmount: Long,
    val discrepancyReason: String?,
    val paymentId: String?,
    val invoiceId: String?,
    val reconciliationTime: String,
    val resolutionAction: ResolutionAction?,
    val nonRevenueReason: NonRevenueReason?,
    val resolutionNote: String?,
    val expenseId: String?,
    val processedAt: String?
)

data class BankTransaction(
    val id: String,
    val accountId: String,
    val transactionTime: String,
    val importedAt: String,
    val amount: Long,
    val transactionType: String,
    val description: String?,
    val balanceAfterTxn: Long?,
    val dataSource: String,
    val importBatchId: String?,
    val reconciliation: Reconciliation?
)

data class PaymentBrief(
    val id: String,
    val invoiceId: String,
    val invoiceCode: String,
    val invoiceStatus: String,
    val paymentAmount: Long,
    val status: String,
    val confirmationSource: String?,
    val transferCode: String?,
    val createdAt: String,
    val confirmedAt: String?
)

data class ReconDetail(
    val transaction: BankTransaction,
    val payment: PaymentBrief?,
    val suggestions: List<PaymentBrief>,
    val allowedActions: List<ResolutionAction>
)

data class UnverifiedPayment(
    val paymentId: String,
    val invoiceId: String,
    val invoiceCode: String,
    val accountId: String,
    val accountName: String,
    val paymentAmount: Long,
    val transferCode: String?,
    val confirmedAt: String,
    val confirmedByName: String?,
    val hoursWaiting: Int
)

data class UnverifiedPage(val items: List<UnverifiedPayment>, val nextCursor: String?, val total: Long, val totalAmount: Long)

/** Bộ lọc danh sách đối soát (không lọc ngày: xem D-5 của spec). */
data class ReconListFilter(val processingStatus: ProcessingStatus? = null, val result: ReconResult? = null, val accountId: String? = null)

data class ResolveParams(
    val action: ResolutionAction,
    val note: String,
    val paymentId: String? = null,
    val categoryId: String? = null,
    val nonRevenueReason: NonRevenueReason? = null
)

/** Cấu hình cột của tệp sao kê. Chỉ số cột 0-based (như API). */
data class ColumnMapping(
    val headerRow: Int,
    val date: Int,
    val description: Int,
    val credit: Int? = null,
    val debit: Int? = null,
    val amount: Int? = null,
    val balance: Int? = null,
    val reference: Int? = null
)

data class InvalidRow(val row: Int, val reason: String)

data class MatchCounts(val matched: Int, val manualConfirmed: Int, val underpaid: Int, val overpaid: Int, val unmatched: Int) {
    val total: Int get() = matched + manualConfirmed + underpaid + overpaid + unmatched
}

data class ImportSummary(
    val importBatchId: String,
    val dryRun: Boolean,
    val accountId: String,
    val mapping: ColumnMapping,
    val dateFrom: String?,
    val dateTo: String?,
    val totalRows: Int,
    val creditRows: Int,
    val debitRows: Int,
    val newRows: Int,
    val duplicateRows: Int,
    val invalidCount: Int,
    val invalidRows: List<InvalidRow>,
    val results: MatchCounts,
    val statementEndBalance: Long?
)

/** Yêu cầu nhập sao kê. Nội dung tệp chỉ nằm trong bộ nhớ. */
class ImportRequest(
    val fileName: String,
    val fileBytes: ByteArray,
    val importBatchId: String,
    val accountId: String,
    val mapping: ColumnMapping,
    val dryRun: Boolean
)

/** Giới hạn của tệp sao kê (khớp backend `MAX_FILE_BYTES`). */
object StatementLimits {
    const val MAX_FILE_BYTES = 5L * 1024 * 1024
    const val MAX_COLUMNS = 40
    const val MAX_HEADER_ROW = 200
    const val NOTE_MAX = 500
    val EXTENSIONS = listOf("xlsx", "xls", "csv")
}

/** Mã lỗi riêng của module (SYSTEM_SPECIFICATION). */
object ReconErrorCode {
    const val ALREADY_RESOLVED = "RECONCILIATION_ALREADY_RESOLVED"
    const val NOT_ALLOWED = "RESOLUTION_NOT_ALLOWED"
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val FILE_TOO_LARGE = "IMPORT_FILE_TOO_LARGE"
    const val FILE_INVALID = "IMPORT_FILE_INVALID"
    const val MAPPING_REQUIRED = "IMPORT_MAPPING_REQUIRED"
    const val ACCOUNT_NOT_BANK = "IMPORT_ACCOUNT_NOT_BANK"
}
