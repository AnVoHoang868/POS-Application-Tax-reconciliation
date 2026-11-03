package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFormat

fun bankAccount(
    id: String = "acc-1",
    name: String = "MB Bank chính",
    type: AccountType = AccountType.BANK,
    status: AccountStatus = AccountStatus.ACTIVE
) = Account(
    id = id, storeId = "s1", name = name, accountType = type, bankCode = null, bankName = "MB Bank",
    accountNumber = "0123456789", accountHolderName = null, branch = null, initialBalance = 0L,
    currentBalance = 0L, currency = "VND", isDefault = false, status = status, createdAt = "2026-01-01T00:00:00Z",
    updatedAt = null
)

fun stagedFile(
    path: String = "/cache/recon_import/f1.xlsx",
    name: String = "saoke.xlsx",
    size: Long = 800_000L,
    format: StatementFormat = StatementFormat.XLSX
) = StagedStatementFile(path, name, size, format)

fun importPreview(
    total: Int = 10,
    credit: Int = 4,
    debit: Int = 6,
    new: Int = 8,
    duplicate: Int = 2,
    invalid: List<InvalidStatementRow> = emptyList(),
    check: BalanceCheck = BalanceCheck.PASSED,
    accountId: String = "acc-1",
    batchId: String = "batch-1",
    expected: ResultCounts? = null,
    results: ResultCounts? = null,
    replayed: Boolean = false
) = ImportPreview(
    importBatchId = batchId, accountId = accountId, profileCode = "MB",
    dateFromIso = "2026-06-08", dateToIso = "2026-09-08",
    totalRows = total, creditRows = credit, debitRows = debit, newRows = new, duplicateRows = duplicate,
    invalidRows = invalid, balanceCheck = check, openingBalance = 1_409_651L, statementEndBalance = 2_520_696L,
    warnings = emptyList(), expectedResults = expected, results = results, replayed = replayed
)

fun apiError(code: String, status: Int = 422, details: Map<String, Any?>? = null) =
    AppError.Api(httpStatus = status, code = code, message = "thông điệp tiếng Việt không dùng để so sánh", details = details)

fun resultSummary(
    unmatched: Int = 1, underpaid: Int = 0, overpaid: Int = 0, matched: Int = 27, manual: Int = 2, replayed: Boolean = false
) = ImportResultSummary(
    accountName = "MB Bank chính", bankName = "MB Bank", last4 = "6789", dateFromIso = "2026-06-08", dateToIso = "2026-09-08",
    newRows = 38, duplicateRows = 3, invalidRows = 1, matched = matched, manualConfirmed = manual,
    underpaid = underpaid, overpaid = overpaid, unmatched = unmatched, replayed = replayed
)
