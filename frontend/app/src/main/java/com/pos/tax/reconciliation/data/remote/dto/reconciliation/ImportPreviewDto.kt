package com.pos.tax.reconciliation.data.remote.dto.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Phản hồi POST /reconciliation/imports (m10-spec 7.3). Chịu được trường lạ (Moshi bỏ qua) và trường thiếu.
 * `expected_results` (xem trước) và `results` (đã ghi) là số thật từ khi backend làm xong bước ghi.
 * Phản hồi không có nội dung giao dịch, tên đối tác hay số tài khoản.
 */
@JsonClass(generateAdapter = true)
data class ImportPreviewDto(
    @Json(name = "import_batch_id") val importBatchId: String? = null,
    @Json(name = "account_id") val accountId: String? = null,
    @Json(name = "profile_code") val profileCode: String? = null,
    @Json(name = "date_range") val dateRange: ImportDateRangeDto? = null,
    @Json(name = "total_rows") val totalRows: Int = 0,
    @Json(name = "credit_rows") val creditRows: Int = 0,
    @Json(name = "debit_rows") val debitRows: Int = 0,
    @Json(name = "new_rows") val newRows: Int = 0,
    @Json(name = "duplicate_rows") val duplicateRows: Int = 0,
    @Json(name = "invalid_rows") val invalidRows: List<InvalidRowDto> = emptyList(),
    @Json(name = "balance_check") val balanceCheck: String? = null,
    @Json(name = "opening_balance") val openingBalance: Long? = null,
    @Json(name = "closing_balance") val closingBalance: Long? = null,
    @Json(name = "statement_end_balance") val statementEndBalance: Long? = null,
    @Json(name = "warnings") val warnings: List<String> = emptyList(),
    @Json(name = "replayed") val replayed: Boolean = false,
    @Json(name = "expected_results") val expectedResults: ResultCountsDto? = null,
    @Json(name = "results") val results: ResultCountsDto? = null
) {
    /** [fallbackBatchId] và [fallbackAccountId] là giá trị đã gửi, dùng khi máy chủ không trả lại. */
    fun toDomain(fallbackBatchId: String, fallbackAccountId: String) = ImportPreview(
        importBatchId = importBatchId ?: fallbackBatchId,
        accountId = accountId ?: fallbackAccountId,
        profileCode = profileCode,
        dateFromIso = dateRange?.from,
        dateToIso = dateRange?.to,
        totalRows = totalRows,
        creditRows = creditRows,
        debitRows = debitRows,
        newRows = newRows,
        duplicateRows = duplicateRows,
        invalidRows = invalidRows.map { InvalidStatementRow(it.row, it.reason.orEmpty()) },
        balanceCheck = BalanceCheck.fromCode(balanceCheck),
        openingBalance = openingBalance,
        statementEndBalance = statementEndBalance ?: closingBalance,
        warnings = warnings,
        expectedResults = expectedResults?.toDomain(),
        results = results?.toDomain(),
        replayed = replayed
    )
}

@JsonClass(generateAdapter = true)
data class ImportDateRangeDto(
    @Json(name = "from") val from: String? = null,
    @Json(name = "to") val to: String? = null
)

@JsonClass(generateAdapter = true)
data class InvalidRowDto(
    @Json(name = "row") val row: Int = 0,
    @Json(name = "reason") val reason: String? = null
)
