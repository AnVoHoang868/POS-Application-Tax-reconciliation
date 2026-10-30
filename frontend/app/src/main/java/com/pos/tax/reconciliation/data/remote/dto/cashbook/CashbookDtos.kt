package com.pos.tax.reconciliation.data.remote.dto.cashbook

import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseAccountRef
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryRef
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategoryStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseLedgerEntry
import com.pos.tax.reconciliation.domain.model.cashbook.ExpensePage
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseStatus
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseSummary
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.domain.model.cashbook.ReportBreakdown
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.domain.model.cashbook.UserRef
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/*
 * DTO của M9 theo ADR-M9-0001 mục 6 (snake_case). API phiếu không bao giờ trả số dư (D-10).
 */

@JsonClass(generateAdapter = true)
data class ExpenseCategoryDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "type") val type: String,
    @Json(name = "is_tax_deductible") val isTaxDeductible: Boolean = false,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = ExpenseCategory(
        id = id,
        name = name,
        type = ExpenseType.fromCode(type),
        isTaxDeductible = isTaxDeductible,
        status = ExpenseCategoryStatus.fromCode(status),
        createdAt = createdAt
    )
}

@JsonClass(generateAdapter = true)
data class CreateExpenseCategoryRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "type") val type: String,
    @Json(name = "is_tax_deductible") val isTaxDeductible: Boolean
)

/** Chỉ các trường khác null được gửi (Moshi bỏ qua null); `type` không bao giờ gửi (bất biến). */
@JsonClass(generateAdapter = true)
data class UpdateExpenseCategoryRequestDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "is_tax_deductible") val isTaxDeductible: Boolean? = null,
    @Json(name = "status") val status: String? = null
)

@JsonClass(generateAdapter = true)
data class AccountOptionDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String,
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "status") val status: String = "ACTIVE"
) {
    fun toDomain() = CashbookAccountOption(
        id = id,
        name = name,
        accountType = AccountType.fromString(accountType),
        bankName = bankName,
        isDefault = isDefault,
        status = AccountStatus.fromString(status)
    )
}

@JsonClass(generateAdapter = true)
data class ExpenseCategoryRefDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "is_tax_deductible") val isTaxDeductible: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ExpenseAccountRefDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String = "CASH"
)

@JsonClass(generateAdapter = true)
data class UserRefDto(
    @Json(name = "id") val id: String,
    @Json(name = "full_name") val fullName: String = ""
)

@JsonClass(generateAdapter = true)
data class ExpenseLedgerEntryDto(
    @Json(name = "id") val id: String,
    @Json(name = "txn_type") val txnType: String,
    @Json(name = "signed_amount") val signedAmount: Long,
    @Json(name = "ref_type") val refType: String? = null,
    @Json(name = "occurred_at") val occurredAt: String
) {
    fun toDomain() = ExpenseLedgerEntry(id, txnType, signedAmount, refType, occurredAt)
}

@JsonClass(generateAdapter = true)
data class ExpenseDto(
    @Json(name = "id") val id: String,
    @Json(name = "expense_code") val expenseCode: String,
    @Json(name = "type") val type: String,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "category") val category: ExpenseCategoryRefDto,
    @Json(name = "account") val account: ExpenseAccountRefDto,
    @Json(name = "is_tax_deductible") val isTaxDeductible: Boolean? = null,
    @Json(name = "amount") val amount: Long,
    @Json(name = "expense_time") val expenseTime: String,
    @Json(name = "recipient_name") val recipientName: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "created_by") val createdBy: UserRefDto? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "voided_at") val voidedAt: String? = null,
    @Json(name = "voided_by") val voidedBy: UserRefDto? = null,
    @Json(name = "void_reason") val voidReason: String? = null,
    @Json(name = "ledger_entries") val ledgerEntries: List<ExpenseLedgerEntryDto> = emptyList()
) {
    fun toDomain() = Expense(
        id = id,
        code = expenseCode,
        type = ExpenseType.fromCode(type),
        status = ExpenseStatus.fromCode(status),
        category = ExpenseCategoryRef(category.id, category.name, category.isTaxDeductible),
        account = ExpenseAccountRef(account.id, account.name, AccountType.fromString(account.accountType)),
        isTaxDeductible = isTaxDeductible,
        amount = amount,
        expenseTime = expenseTime,
        recipientName = recipientName,
        description = description,
        createdBy = createdBy?.let { UserRef(it.id, it.fullName) },
        createdAt = createdAt,
        voidedAt = voidedAt,
        voidedBy = voidedBy?.let { UserRef(it.id, it.fullName) },
        voidReason = voidReason,
        ledgerEntries = ledgerEntries.map { it.toDomain() }
    )
}

@JsonClass(generateAdapter = true)
data class ExpenseSummaryDto(
    @Json(name = "total_expense") val totalExpense: Long = 0,
    @Json(name = "total_other_income") val totalOtherIncome: Long = 0,
    @Json(name = "count") val count: Long = 0
) {
    fun toDomain() = ExpenseSummary(totalExpense, totalOtherIncome, count)
}

@JsonClass(generateAdapter = true)
data class ExpenseListDto(
    @Json(name = "items") val items: List<ExpenseDto> = emptyList(),
    @Json(name = "summary") val summary: ExpenseSummaryDto? = null,
    @Json(name = "next_cursor") val nextCursor: String? = null,
    @Json(name = "total") val total: Long? = null
) {
    fun toDomain() = ExpensePage(items.map { it.toDomain() }, summary?.toDomain(), nextCursor, total)
}

/** `expense_time` null thì Moshi bỏ trường: máy chủ lấy giờ nhận request (BR-M9-15). */
@JsonClass(generateAdapter = true)
data class CreateExpenseRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "category_id") val categoryId: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "amount") val amount: Long,
    @Json(name = "expense_time") val expenseTime: String? = null,
    @Json(name = "recipient_name") val recipientName: String? = null,
    @Json(name = "description") val description: String? = null
)

@JsonClass(generateAdapter = true)
data class VoidExpenseRequestDto(
    @Json(name = "reason") val reason: String
)

@JsonClass(generateAdapter = true)
data class ReportBreakdownDto(
    @Json(name = "txn_type") val txnType: String,
    @Json(name = "total_in") val totalIn: Long = 0,
    @Json(name = "total_out") val totalOut: Long = 0,
    @Json(name = "count") val count: Long = 0
) {
    fun toDomain() = ReportBreakdown(txnType, totalIn, totalOut, count)
}

@JsonClass(generateAdapter = true)
data class ReportLineDto(
    @Json(name = "id") val id: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "account_name") val accountName: String? = null,
    @Json(name = "txn_type") val txnType: String,
    @Json(name = "signed_amount") val signedAmount: Long,
    @Json(name = "balance_after") val balanceAfter: Long? = null,
    @Json(name = "ref_type") val refType: String? = null,
    @Json(name = "ref_id") val refId: String? = null,
    @Json(name = "expense_code") val expenseCode: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "occurred_at") val occurredAt: String
) {
    fun toDomain() = ReportLine(
        id, accountId, accountName, txnType, signedAmount, balanceAfter, refType, refId, expenseCode, note, occurredAt
    )
}

@JsonClass(generateAdapter = true)
data class CashbookReportDto(
    @Json(name = "account_id") val accountId: String? = null,
    @Json(name = "from") val from: String,
    @Json(name = "to") val to: String,
    @Json(name = "as_of") val asOf: String? = null,
    @Json(name = "opening_balance") val openingBalance: Long = 0,
    @Json(name = "total_in") val totalIn: Long = 0,
    @Json(name = "total_out") val totalOut: Long = 0,
    @Json(name = "closing_balance") val closingBalance: Long = 0,
    @Json(name = "breakdown") val breakdown: List<ReportBreakdownDto> = emptyList(),
    @Json(name = "items") val items: List<ReportLineDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null,
    @Json(name = "total") val total: Long? = null
) {
    fun toDomain() = CashbookReport(
        accountId = accountId,
        from = from,
        to = to,
        asOf = asOf,
        openingBalance = openingBalance,
        totalIn = totalIn,
        totalOut = totalOut,
        closingBalance = closingBalance,
        breakdown = breakdown.map { it.toDomain() },
        items = items.map { it.toDomain() },
        nextCursor = nextCursor,
        total = total
    )
}
