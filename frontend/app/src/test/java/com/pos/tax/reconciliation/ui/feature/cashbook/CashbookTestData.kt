package com.pos.tax.reconciliation.ui.feature.cashbook

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.util.AppClock
import com.pos.tax.reconciliation.core.util.IsoDate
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
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.domain.model.cashbook.UserRef
import io.mockk.every
import io.mockk.mockk

/** 2026-10-28 10:00 giờ Việt Nam (03:00 UTC). */
val NOW: Long = IsoDate.toMillis("2026-10-28T03:00:00Z")!!

fun fakeClock(now: () -> Long = { NOW }): AppClock = mockk<AppClock>().also { every { it.nowMillis() } answers { now() } }

fun category(
    id: String = "c1", name: String = "Tiền điện", type: ExpenseType = ExpenseType.EXPENSE,
    tax: Boolean = true, status: ExpenseCategoryStatus = ExpenseCategoryStatus.ACTIVE
) = ExpenseCategory(id, name, type, tax, status, "2026-10-01T00:00:00Z")

fun accountOption(
    id: String = "a1", name: String = "Tiền mặt", type: AccountType = AccountType.CASH,
    status: AccountStatus = AccountStatus.ACTIVE, default: Boolean = false
) = CashbookAccountOption(id, name, type, null, default, status)

fun expense(
    id: String = "e1", code: String = "PC000001", type: ExpenseType = ExpenseType.EXPENSE,
    status: ExpenseStatus = ExpenseStatus.ACTIVE, amount: Long = 1_500_000, voidedBy: String? = null,
    voidReason: String? = null, time: String = "2026-10-28T02:00:00Z"
) = Expense(
    id = id, code = code, type = type, status = status,
    category = ExpenseCategoryRef("c1", "Tiền điện", true),
    account = ExpenseAccountRef("a1", "Tiền mặt", AccountType.CASH),
    isTaxDeductible = true, amount = amount, expenseTime = time, recipientName = "EVN", description = "Tháng 10",
    createdBy = UserRef("u1", "Nguyễn Văn A"), createdAt = time,
    voidedAt = if (voidedBy != null) "2026-10-28T03:00:00Z" else null,
    voidedBy = voidedBy?.let { UserRef(it, "Chủ") }, voidReason = voidReason,
    ledgerEntries = listOf(ExpenseLedgerEntry("l1", "EXPENSE_OUT", -amount, "EXPENSE", time))
)

fun page(
    items: List<Expense> = emptyList(), summary: ExpenseSummary? = ExpenseSummary(0, 0, 0),
    next: String? = null, total: Long? = items.size.toLong()
) = ExpensePage(items, summary, next, total)

fun reportLine(
    id: String = "r1", txn: String = "EXPENSE_OUT", signed: Long = -1_500_000, code: String? = "PC000001",
    refType: String? = "EXPENSE", balanceAfter: Long? = 3_500_000
) = ReportLine(id, "a1", "Tiền mặt", txn, signed, balanceAfter, refType, "e1", code, null, "2026-10-28T02:00:00Z")

fun report(
    items: List<ReportLine> = emptyList(), next: String? = null, total: Long? = items.size.toLong(),
    opening: Long = 5_000_000, totalIn: Long = 300_000, totalOut: Long = 3_500_000, closing: Long = 1_800_000,
    accountId: String? = null
) = CashbookReport(
    accountId = accountId, from = "2026-10-01", to = "2026-10-28", asOf = "2026-10-28T03:00:00Z",
    openingBalance = opening, totalIn = totalIn, totalOut = totalOut, closingBalance = closing,
    breakdown = emptyList(), items = items, nextCursor = next, total = total
)

fun apiError(
    code: String, status: Int = 422, details: Map<String, Any?>? = null, message: String = "msg"
) = AppError.Api(httpStatus = status, code = code, message = message, details = details)
