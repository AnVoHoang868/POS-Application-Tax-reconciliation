package com.pos.tax.reconciliation.data.remote.dto.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.AccountBalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidRow
import com.pos.tax.reconciliation.domain.model.reconciliation.MatchCounts
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.PaymentBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.Reconciliation
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ResultCount
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// DTOs of M10 (backend `modules/reconciliation/schemas.py`). Descriptions, notes and bank data are never logged.

@JsonClass(generateAdapter = true)
data class ResultCountDto(
    @Json(name = "result") val result: String = "",
    @Json(name = "processing_status") val processingStatus: String = "",
    @Json(name = "count") val count: Int = 0,
    @Json(name = "amount") val amount: Long = 0
)

@JsonClass(generateAdapter = true)
data class AccountBalanceCheckDto(
    @Json(name = "account_id") val accountId: String,
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "book_balance") val bookBalance: Long = 0,
    @Json(name = "statement_balance") val statementBalance: Long? = null,
    @Json(name = "statement_time") val statementTime: String? = null,
    @Json(name = "difference") val difference: Long? = null,
    @Json(name = "last_imported_at") val lastImportedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ReconDashboardDto(
    @Json(name = "counts") val counts: List<ResultCountDto> = emptyList(),
    @Json(name = "pending_count") val pendingCount: Int = 0,
    @Json(name = "pending_amount") val pendingAmount: Long = 0,
    @Json(name = "unverified_payment_count") val unverifiedPaymentCount: Int = 0,
    @Json(name = "accounts") val accounts: List<AccountBalanceCheckDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ReconciliationDto(
    @Json(name = "id") val id: String,
    @Json(name = "result") val result: String = "",
    @Json(name = "processing_status") val processingStatus: String = "",
    @Json(name = "expected_amount") val expectedAmount: Long = 0,
    @Json(name = "actual_amount") val actualAmount: Long = 0,
    @Json(name = "difference_amount") val differenceAmount: Long = 0,
    @Json(name = "discrepancy_reason") val discrepancyReason: String? = null,
    @Json(name = "payment_id") val paymentId: String? = null,
    @Json(name = "invoice_id") val invoiceId: String? = null,
    @Json(name = "reconciliation_time") val reconciliationTime: String = "",
    @Json(name = "resolution_action") val resolutionAction: String? = null,
    @Json(name = "non_revenue_reason") val nonRevenueReason: String? = null,
    @Json(name = "resolution_note") val resolutionNote: String? = null,
    @Json(name = "expense_id") val expenseId: String? = null,
    @Json(name = "processed_at") val processedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class BankTransactionDto(
    @Json(name = "id") val id: String,
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "transaction_time") val transactionTime: String = "",
    @Json(name = "imported_at") val importedAt: String = "",
    @Json(name = "amount") val amount: Long = 0,
    @Json(name = "transaction_type") val transactionType: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "balance_after_txn") val balanceAfterTxn: Long? = null,
    @Json(name = "data_source") val dataSource: String = "",
    @Json(name = "import_batch_id") val importBatchId: String? = null,
    @Json(name = "reconciliation") val reconciliation: ReconciliationDto? = null
)

@JsonClass(generateAdapter = true)
data class BankTransactionPageDto(
    @Json(name = "items") val items: List<BankTransactionDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null
)

@JsonClass(generateAdapter = true)
data class PaymentBriefDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "invoice_status") val invoiceStatus: String = "",
    @Json(name = "payment_amount") val paymentAmount: Long = 0,
    @Json(name = "status") val status: String = "",
    @Json(name = "confirmation_source") val confirmationSource: String? = null,
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "created_at") val createdAt: String = "",
    @Json(name = "confirmed_at") val confirmedAt: String? = null
)

/** Detail is a bank transaction plus payment, suggestions and the actions the server allows. */
@JsonClass(generateAdapter = true)
data class ReconDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "transaction_time") val transactionTime: String = "",
    @Json(name = "imported_at") val importedAt: String = "",
    @Json(name = "amount") val amount: Long = 0,
    @Json(name = "transaction_type") val transactionType: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "balance_after_txn") val balanceAfterTxn: Long? = null,
    @Json(name = "data_source") val dataSource: String = "",
    @Json(name = "import_batch_id") val importBatchId: String? = null,
    @Json(name = "reconciliation") val reconciliation: ReconciliationDto? = null,
    @Json(name = "payment") val payment: PaymentBriefDto? = null,
    @Json(name = "suggestions") val suggestions: List<PaymentBriefDto> = emptyList(),
    @Json(name = "allowed_actions") val allowedActions: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class UnverifiedPaymentDto(
    @Json(name = "payment_id") val paymentId: String,
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "payment_amount") val paymentAmount: Long = 0,
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "confirmed_at") val confirmedAt: String = "",
    @Json(name = "confirmed_by_name") val confirmedByName: String? = null,
    @Json(name = "hours_waiting") val hoursWaiting: Int = 0
)

@JsonClass(generateAdapter = true)
data class UnverifiedPageDto(
    @Json(name = "items") val items: List<UnverifiedPaymentDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null,
    @Json(name = "total") val total: Long = 0,
    @Json(name = "total_amount") val totalAmount: Long = 0
)

@JsonClass(generateAdapter = true)
data class ResolveRequestDto(
    @Json(name = "action") val action: String,
    @Json(name = "note") val note: String,
    @Json(name = "payment_id") val paymentId: String? = null,
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "non_revenue_reason") val nonRevenueReason: String? = null
)

@JsonClass(generateAdapter = true)
data class ColumnMappingDto(
    @Json(name = "header_row") val headerRow: Int,
    @Json(name = "date") val date: Int,
    @Json(name = "description") val description: Int,
    @Json(name = "credit") val credit: Int? = null,
    @Json(name = "debit") val debit: Int? = null,
    @Json(name = "amount") val amount: Int? = null,
    @Json(name = "balance") val balance: Int? = null,
    @Json(name = "reference") val reference: Int? = null
)

@JsonClass(generateAdapter = true)
data class ImportMappingRequestDto(
    @Json(name = "account_id") val accountId: String,
    @Json(name = "mapping") val mapping: ColumnMappingDto
)

@JsonClass(generateAdapter = true)
data class InvalidRowDto(
    @Json(name = "row") val row: Int = 0,
    @Json(name = "reason") val reason: String = ""
)

@JsonClass(generateAdapter = true)
data class MatchCountsDto(
    @Json(name = "matched") val matched: Int = 0,
    @Json(name = "manual_confirmed") val manualConfirmed: Int = 0,
    @Json(name = "underpaid") val underpaid: Int = 0,
    @Json(name = "overpaid") val overpaid: Int = 0,
    @Json(name = "unmatched") val unmatched: Int = 0
)

@JsonClass(generateAdapter = true)
data class ImportSummaryDto(
    @Json(name = "import_batch_id") val importBatchId: String = "",
    @Json(name = "dry_run") val dryRun: Boolean = true,
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "mapping") val mapping: ColumnMappingDto,
    @Json(name = "date_from") val dateFrom: String? = null,
    @Json(name = "date_to") val dateTo: String? = null,
    @Json(name = "total_rows") val totalRows: Int = 0,
    @Json(name = "credit_rows") val creditRows: Int = 0,
    @Json(name = "debit_rows") val debitRows: Int = 0,
    @Json(name = "new_rows") val newRows: Int = 0,
    @Json(name = "duplicate_rows") val duplicateRows: Int = 0,
    @Json(name = "invalid_count") val invalidCount: Int = 0,
    @Json(name = "invalid_rows") val invalidRows: List<InvalidRowDto> = emptyList(),
    @Json(name = "results") val results: MatchCountsDto = MatchCountsDto(),
    @Json(name = "statement_end_balance") val statementEndBalance: Long? = null
)

// ---- Mappers (DTO -> domain, domain -> request) ----

fun ReconDashboardDto.toDomain() = ReconDashboard(
    counts = counts.mapNotNull { c ->
        ReconResult.fromCode(c.result)?.let { ResultCount(it, ProcessingStatus.fromCode(c.processingStatus), c.count, c.amount) }
    },
    pendingCount = pendingCount,
    pendingAmount = pendingAmount,
    unverifiedPaymentCount = unverifiedPaymentCount,
    accounts = accounts.map {
        AccountBalanceCheck(it.accountId, it.accountName, it.bookBalance, it.statementBalance, it.statementTime, it.difference, it.lastImportedAt)
    }
)

fun ReconciliationDto.toDomain() = Reconciliation(
    id = id,
    result = ReconResult.fromCode(result),
    status = ProcessingStatus.fromCode(processingStatus),
    expectedAmount = expectedAmount,
    actualAmount = actualAmount,
    differenceAmount = differenceAmount,
    discrepancyReason = discrepancyReason,
    paymentId = paymentId,
    invoiceId = invoiceId,
    reconciliationTime = reconciliationTime,
    resolutionAction = ResolutionAction.fromCode(resolutionAction),
    nonRevenueReason = NonRevenueReason.fromCode(nonRevenueReason),
    resolutionNote = resolutionNote,
    expenseId = expenseId,
    processedAt = processedAt
)

fun BankTransactionDto.toDomain() = BankTransaction(
    id, accountId, transactionTime, importedAt, amount, transactionType, description, balanceAfterTxn, dataSource,
    importBatchId, reconciliation?.toDomain()
)

fun PaymentBriefDto.toDomain() = PaymentBrief(
    id, invoiceId, invoiceCode, invoiceStatus, paymentAmount, status, confirmationSource, transferCode, createdAt, confirmedAt
)

fun ReconDetailDto.toDomain() = ReconDetail(
    transaction = BankTransaction(
        id, accountId, transactionTime, importedAt, amount, transactionType, description, balanceAfterTxn, dataSource,
        importBatchId, reconciliation?.toDomain()
    ),
    payment = payment?.toDomain(),
    suggestions = suggestions.map { it.toDomain() },
    // Unknown action codes from a newer server are dropped: the app cannot offer what it cannot send.
    allowedActions = allowedActions.mapNotNull { ResolutionAction.fromCode(it) }
)

fun UnverifiedPageDto.toDomain() = UnverifiedPage(
    items = items.map {
        UnverifiedPayment(
            it.paymentId, it.invoiceId, it.invoiceCode, it.accountId, it.accountName, it.paymentAmount, it.transferCode,
            it.confirmedAt, it.confirmedByName, it.hoursWaiting
        )
    },
    nextCursor = nextCursor,
    total = total,
    totalAmount = totalAmount
)

fun ColumnMappingDto.toDomain() = ColumnMapping(headerRow, date, description, credit, debit, amount, balance, reference)

fun ColumnMapping.toDto() = ColumnMappingDto(headerRow, date, description, credit, debit, amount, balance, reference)

fun ResolveParams.toDto() = ResolveRequestDto(action.code, note, paymentId, categoryId, nonRevenueReason?.code)

fun ImportSummaryDto.toDomain() = ImportSummary(
    importBatchId = importBatchId,
    dryRun = dryRun,
    accountId = accountId,
    mapping = mapping.toDomain(),
    dateFrom = dateFrom,
    dateTo = dateTo,
    totalRows = totalRows,
    creditRows = creditRows,
    debitRows = debitRows,
    newRows = newRows,
    duplicateRows = duplicateRows,
    invalidCount = invalidCount,
    invalidRows = invalidRows.map { InvalidRow(it.row, it.reason) },
    results = MatchCounts(results.matched, results.manualConfirmed, results.underpaid, results.overpaid, results.unmatched),
    statementEndBalance = statementEndBalance
)
