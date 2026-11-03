package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTxnBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTxnFull
import com.pos.tax.reconciliation.domain.model.reconciliation.DashboardAccount
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentSuggestion
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListItem
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.RelatedPayment
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionInfo
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts

fun apiErr(code: String, status: Int = 422, details: Map<String, Any?>? = null) =
    AppError.Api(httpStatus = status, code = code, message = "thông điệp tiếng Việt không dùng để so sánh", details = details)

fun txnBrief(
    id: String = "tx-1",
    amount: Long = 300_000L,
    time: String = "2026-10-05T09:12:33+07:00",
    name: String? = "NGUYEN VAN A",
    description: String? = "chuyen khoan"
) = BankTxnBrief(
    id = id, accountId = "acc-1", accountName = "MB Bank chính", transactionTimeIso = time, amount = amount,
    description = description, counterpartyName = name, counterpartyAccountMasked = "******1234"
)

fun listItem(
    id: String = "rec-1",
    result: ReconResult = ReconResult.UNMATCHED,
    status: ProcessingStatus = ProcessingStatus.UNHANDLED,
    amount: Long = 300_000L,
    time: String = "2026-10-05T09:12:33+07:00",
    action: ResolveAction? = null,
    reason: String? = "NO_CODE"
) = ReconListItem(
    id = id, result = result, discrepancyReason = reason, status = status, resolutionAction = action, paymentId = null,
    expectedAmount = 0L, actualAmount = amount, differenceAmount = amount, txn = txnBrief(id = "tx-$id", amount = amount, time = time)
)

fun suggestion(id: String = "pay-1", amount: Long = 300_000L, same: Boolean = true, bp: Int = 0) = PaymentSuggestion(
    paymentId = id, invoiceId = "inv-$id", invoiceCode = "HD-$id", transferCode = "PTK7M2Q9XR", paymentAmount = amount,
    createdAtIso = "2026-10-05T07:00:00+07:00", sameAmount = same, differenceBp = bp
)

fun reconDetail(
    id: String = "rec-1",
    result: ReconResult = ReconResult.UNMATCHED,
    status: ProcessingStatus = ProcessingStatus.UNHANDLED,
    amount: Long = 300_000L,
    allowed: List<ResolveAction> = listOf(ResolveAction.MATCH_TO_PAYMENT, ResolveAction.RECORD_OTHER_INCOME, ResolveAction.IGNORE),
    suggestions: List<PaymentSuggestion> = listOf(suggestion()),
    resolution: ResolutionInfo? = null,
    related: RelatedPayment? = null,
    reason: String? = "NO_CODE"
) = ReconDetail(
    id = id, result = result, discrepancyReason = reason, status = status,
    reconciliationTimeIso = "2026-11-03T08:00:00+07:00", expectedAmount = 0L, actualAmount = amount, differenceAmount = amount,
    txn = BankTxnFull(txnBrief(amount = amount), "MB", "2026-11-03T08:00:00+07:00", 2_520_696L, "CREDIT", "STATEMENT_IMPORT"),
    relatedPayment = related, suggestions = suggestions, allowedActions = allowed, resolution = resolution
)

fun dashboardAccount(
    id: String = "acc-1",
    last: String? = "2026-11-01T08:00:00+07:00",
    overdue: Boolean = false,
    book: Long = 2_520_696L,
    statement: Long? = 2_520_696L,
    diff: Long? = 0L
) = DashboardAccount(
    accountId = id, accountName = "MB Bank chính", accountStatus = "ACTIVE", lastImportAtIso = last, importOverdue = overdue,
    bookBalance = book, statementBalance = statement, statementBalanceAtIso = "2026-11-01T07:00:00+07:00", difference = diff
)

fun dashboard(
    counts: ResultCounts = ResultCounts(matched = 27, manualConfirmed = 2, underpaid = 1, unmatched = 3),
    unhandled: Int = 4,
    pendingAmount: Long = 859_000L,
    accounts: List<DashboardAccount> = listOf(dashboardAccount())
) = ReconDashboard(
    counts = counts, unhandledCount = unhandled, pendingCount = unhandled, pendingAmount = pendingAmount,
    unverifiedCount = 2, graceHours = 48, importWarningDays = 7, accounts = accounts
)
