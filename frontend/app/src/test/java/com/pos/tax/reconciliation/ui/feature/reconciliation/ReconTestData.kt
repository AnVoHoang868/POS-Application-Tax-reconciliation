package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.AccountBalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.MatchCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.Reconciliation
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCount
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment

fun reconciliation(
    id: String = "r1",
    result: ReconResult = ReconResult.UNMATCHED,
    status: ProcessingStatus = ProcessingStatus.UNHANDLED,
    amount: Long = 500_000
) = Reconciliation(
    id = id, result = result, status = status, expectedAmount = 0, actualAmount = amount, differenceAmount = amount,
    discrepancyReason = null, paymentId = null, invoiceId = null, reconciliationTime = "2026-11-20T03:00:00Z",
    resolutionAction = null, nonRevenueReason = null, resolutionNote = null, expenseId = null, processedAt = null
)

fun bankTxn(id: String = "t1", amount: Long = 500_000, rec: Reconciliation? = reconciliation(id = "r-$id", amount = amount)) =
    BankTransaction(
        id = id, accountId = "a1", transactionTime = "2026-11-20T02:00:00Z", importedAt = "2026-11-20T03:00:00Z", amount = amount,
        transactionType = "CREDIT", description = "CK mua hang", balanceAfterTxn = null, dataSource = "IMPORT",
        importBatchId = null, reconciliation = rec
    )

fun payment(id: String = "p1", amount: Long = 500_000) = PaymentBrief(
    id = id, invoiceId = "i1", invoiceCode = "HD000001", invoiceStatus = "PENDING_PAYMENT", paymentAmount = amount,
    status = "PENDING", confirmationSource = null, transferCode = "PT1234", createdAt = "2026-11-20T01:00:00Z", confirmedAt = null
)

fun detail(
    allowed: List<ResolutionAction> = listOf(ResolutionAction.MATCH_TO_PAYMENT, ResolutionAction.RECORD_OTHER_INCOME, ResolutionAction.CLASSIFY_NON_REVENUE),
    suggestions: List<PaymentBrief> = listOf(payment()),
    txn: BankTransaction = bankTxn()
) = ReconDetail(txn, payment = null, suggestions = suggestions, allowedActions = allowed)

fun dashboard(accounts: List<AccountBalanceCheck> = emptyList()) = ReconDashboard(
    counts = listOf(
        ResultCount(ReconResult.MATCHED, ProcessingStatus.RESOLVED, 5, 1_000_000),
        ResultCount(ReconResult.MANUAL_CONFIRMED, ProcessingStatus.RESOLVED, 2, 400_000),
        ResultCount(ReconResult.UNDERPAID, ProcessingStatus.UNHANDLED, 1, 100_000)
    ),
    pendingCount = 1, pendingAmount = 100_000, unverifiedPaymentCount = 3, accounts = accounts
)

fun unverified(id: String = "u1") = UnverifiedPayment(id, "i1", "HD000002", "a1", "VCB", 300_000, "PT1", "2026-11-19T01:00:00Z", "Thu ngan", 30)

fun unverifiedPage(items: List<UnverifiedPayment> = listOf(unverified()), next: String? = null) = UnverifiedPage(items, next, items.size.toLong(), items.sumOf { it.paymentAmount })

fun bankAccount(id: String = "a1", type: AccountType = AccountType.BANK, status: AccountStatus = AccountStatus.ACTIVE) = Account(
    id = id, storeId = "s1", name = "VCB $id", accountType = type, bankName = "Vietcombank", accountNumber = null,
    accountHolderName = null, branch = null, initialBalance = 0, currentBalance = 0, currency = "VND", isDefault = false,
    status = status, createdAt = "2026-01-01T00:00:00Z", updatedAt = null
)

fun mapping() = ColumnMapping(headerRow = 2, date = 0, description = 3, credit = 4, debit = 5, balance = 6)

fun importSummary(dryRun: Boolean, newRows: Int = 3) = ImportSummary(
    importBatchId = "b1", dryRun = dryRun, accountId = "a1", mapping = mapping(), dateFrom = null, dateTo = null,
    totalRows = newRows + 1, creditRows = newRows, debitRows = 1, newRows = newRows, duplicateRows = 1, invalidCount = 0,
    invalidRows = emptyList(), results = MatchCounts(1, 0, 1, 0, 1), statementEndBalance = null
)

fun apiErr(code: String, status: Int = 409) = AppError.Api(httpStatus = status, code = code, message = "msg")
