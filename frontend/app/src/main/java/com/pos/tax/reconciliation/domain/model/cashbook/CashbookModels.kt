package com.pos.tax.reconciliation.domain.model.cashbook

import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType

/** Loại phiếu thu chi (ADR-M9-0001 mục 4.6): chi hoặc thu khác. Suy từ danh mục, bất biến. */
enum class ExpenseType(val code: String) {
    EXPENSE("EXPENSE"),
    OTHER_INCOME("OTHER_INCOME");

    companion object {
        fun fromCode(code: String?): ExpenseType = entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EXPENSE
    }
}

enum class ExpenseStatus(val code: String) {
    ACTIVE("ACTIVE"),
    VOIDED("VOIDED");

    companion object {
        fun fromCode(code: String?): ExpenseStatus = entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ACTIVE
    }
}

enum class ExpenseCategoryStatus(val code: String) {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE");

    companion object {
        fun fromCode(code: String?): ExpenseCategoryStatus =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ACTIVE
    }
}

data class ExpenseCategory(
    val id: String,
    val name: String,
    val type: ExpenseType,
    /** Cờ hiện hành của danh mục; không dùng để nói về phiếu cũ (D-14). */
    val isTaxDeductible: Boolean,
    val status: ExpenseCategoryStatus,
    val createdAt: String? = null
) {
    val isActive: Boolean get() = status == ExpenseCategoryStatus.ACTIVE
}

/** Tài khoản để chọn trong form và bộ lọc: KHÔNG có số dư (ADR D-09). */
data class CashbookAccountOption(
    val id: String,
    val name: String,
    val accountType: AccountType,
    val bankName: String?,
    val isDefault: Boolean,
    val status: AccountStatus
) {
    val isActive: Boolean get() = status == AccountStatus.ACTIVE
}

data class ExpenseCategoryRef(val id: String, val name: String, val isTaxDeductible: Boolean)

data class ExpenseAccountRef(val id: String, val name: String, val accountType: AccountType)

data class UserRef(val id: String, val fullName: String)

/** Dòng sổ cái của một phiếu (E7). Không có số dư sau (D-10). */
data class ExpenseLedgerEntry(
    val id: String,
    val txnType: String,
    val signedAmount: Long,
    val refType: String?,
    val occurredAt: String
) {
    val isReversal: Boolean get() = refType == REF_EXPENSE_VOID

    companion object {
        const val REF_EXPENSE_VOID = "EXPENSE_VOID"
    }
}

data class Expense(
    val id: String,
    val code: String,
    val type: ExpenseType,
    val status: ExpenseStatus,
    val category: ExpenseCategoryRef,
    val account: ExpenseAccountRef,
    /** Cờ trừ thuế tại thời điểm lập phiếu (D-14); null nếu API chưa trả. */
    val isTaxDeductible: Boolean?,
    val amount: Long,
    val expenseTime: String,
    val recipientName: String?,
    val description: String?,
    val createdBy: UserRef?,
    val createdAt: String?,
    val voidedAt: String?,
    val voidedBy: UserRef?,
    val voidReason: String?,
    val ledgerEntries: List<ExpenseLedgerEntry> = emptyList()
) {
    val isVoided: Boolean get() = status == ExpenseStatus.VOIDED
}

/** Tổng theo cùng bộ lọc, không tính phiếu đã hủy (D-15). */
data class ExpenseSummary(val totalExpense: Long, val totalOtherIncome: Long, val count: Long) {
    val net: Long get() = totalOtherIncome - totalExpense
}

data class ExpensePage(
    val items: List<Expense>,
    /** null khi máy chủ chưa trả `summary`: giao diện ẩn thẻ tổng, không tự cộng. */
    val summary: ExpenseSummary?,
    val nextCursor: String?,
    val total: Long?
)

/** Bộ lọc danh sách phiếu. `from`/`to` là "yyyy-MM-dd" giờ Việt Nam. */
data class ExpenseFilter(
    val type: ExpenseType? = null,
    val from: String? = null,
    val to: String? = null,
    val categoryId: String? = null,
    val accountId: String? = null,
    val status: ExpenseStatus? = null
)

/** Tham số lập phiếu. [expenseTime] null nghĩa là không gửi `expense_time` (máy chủ lấy lúc nhận). */
data class CreateExpenseParams(
    val id: String,
    val categoryId: String,
    val accountId: String,
    val amount: Long,
    val expenseTime: String?,
    val recipientName: String?,
    val description: String?
)

data class ReportBreakdown(val txnType: String, val totalIn: Long, val totalOut: Long, val count: Long)

data class ReportLine(
    val id: String,
    val accountId: String,
    val accountName: String?,
    val txnType: String,
    val signedAmount: Long,
    /** Số dư của chính tài khoản sau dòng này; chỉ hiển thị khi xem một tài khoản. */
    val balanceAfter: Long?,
    val refType: String?,
    val refId: String?,
    val expenseCode: String?,
    val note: String?,
    val occurredAt: String
)

data class CashbookReport(
    val accountId: String?,
    val from: String,
    val to: String,
    val asOf: String?,
    val openingBalance: Long,
    val totalIn: Long,
    val totalOut: Long,
    val closingBalance: Long,
    val breakdown: List<ReportBreakdown>,
    val items: List<ReportLine>,
    val nextCursor: String?,
    val total: Long?
)

/** Mã lỗi riêng của M9 (ADR-M9-0001 mục 6.5); logic dựa vào mã, không so chuỗi thông báo. */
object CashbookErrorCode {
    const val AMOUNT_INVALID = "EXPENSE_AMOUNT_INVALID"
    const val TIME_OUT_OF_RANGE = "EXPENSE_TIME_OUT_OF_RANGE"
    const val CATEGORY_INACTIVE = "EXPENSE_CATEGORY_INACTIVE"
    const val CATEGORY_NAME_USED = "EXPENSE_CATEGORY_NAME_ALREADY_USED"
    const val ALREADY_VOIDED = "EXPENSE_ALREADY_VOIDED"
    const val BALANCE_INSUFFICIENT = "ACCOUNT_BALANCE_INSUFFICIENT"
    const val ACCOUNT_CLOSED = "ACCOUNT_CLOSED"
    const val REPORT_RANGE_TOO_LARGE = "REPORT_RANGE_TOO_LARGE"
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val NOT_FOUND = "NOT_FOUND"
    const val DUPLICATE_REQUEST = "DUPLICATE_REQUEST"
    const val STATE_CONFLICT = "STATE_CONFLICT"
    const val PERMISSION_DENIED = "PERMISSION_DENIED"
    const val SUBSCRIPTION_READ_ONLY = "SUBSCRIPTION_READ_ONLY"
}
