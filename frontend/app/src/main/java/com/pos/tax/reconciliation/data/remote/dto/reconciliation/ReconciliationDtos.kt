package com.pos.tax.reconciliation.data.remote.dto.reconciliation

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
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/*
 * Hợp đồng JSON của M10 (m10-spec 7.6.4, 7.6.5, 7.6.9; backend schemas.py): snake_case, chịu trường lạ và trường thiếu.
 * Không có số tài khoản đối tác đầy đủ: `counterparty_account` đã được máy chủ che (******1234).
 */

@JsonClass(generateAdapter = true)
data class ResultCountsDto(
    @Json(name = "matched") val matched: Int = 0,
    @Json(name = "manual_confirmed") val manualConfirmed: Int = 0,
    @Json(name = "underpaid") val underpaid: Int = 0,
    @Json(name = "overpaid") val overpaid: Int = 0,
    @Json(name = "unmatched") val unmatched: Int = 0
) {
    fun toDomain() = ResultCounts(matched, manualConfirmed, underpaid, overpaid, unmatched)
}

@JsonClass(generateAdapter = true)
data class BankTxnBriefDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "transaction_time") val transactionTime: String = "",
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "description") val description: String? = null,
    @Json(name = "counterparty_name") val counterpartyName: String? = null,
    @Json(name = "counterparty_account") val counterpartyAccount: String? = null,
    // Chỉ có ở chi tiết
    @Json(name = "provider") val provider: String? = null,
    @Json(name = "imported_at") val importedAt: String? = null,
    @Json(name = "balance_after_txn") val balanceAfterTxn: Long? = null,
    @Json(name = "transaction_type") val transactionType: String? = null,
    @Json(name = "data_source") val dataSource: String? = null
) {
    fun toBrief() = BankTxnBrief(
        id = id,
        accountId = accountId,
        accountName = accountName,
        transactionTimeIso = transactionTime,
        amount = amount,
        description = description?.takeIf { it.isNotBlank() },
        counterpartyName = counterpartyName?.takeIf { it.isNotBlank() },
        counterpartyAccountMasked = counterpartyAccount?.takeIf { it.isNotBlank() }
    )

    fun toFull() = BankTxnFull(
        brief = toBrief(),
        provider = provider,
        importedAtIso = importedAt,
        balanceAfter = balanceAfterTxn,
        transactionType = transactionType,
        dataSource = dataSource
    )
}

@JsonClass(generateAdapter = true)
data class ReconItemDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "result") val result: String? = null,
    @Json(name = "discrepancy_reason") val discrepancyReason: String? = null,
    @Json(name = "processing_status") val processingStatus: String? = null,
    @Json(name = "resolution_action") val resolutionAction: String? = null,
    @Json(name = "payment_id") val paymentId: String? = null,
    @Json(name = "expected_amount") val expectedAmount: Long = 0L,
    @Json(name = "actual_amount") val actualAmount: Long = 0L,
    @Json(name = "difference_amount") val differenceAmount: Long = 0L,
    @Json(name = "bank_transaction") val bankTransaction: BankTxnBriefDto = BankTxnBriefDto()
) {
    fun toDomain() = ReconListItem(
        id = id,
        result = ReconResult.fromCode(result),
        discrepancyReason = discrepancyReason,
        status = ProcessingStatus.fromCode(processingStatus),
        resolutionAction = ResolveAction.fromCode(resolutionAction),
        paymentId = paymentId,
        expectedAmount = expectedAmount,
        actualAmount = actualAmount,
        differenceAmount = differenceAmount,
        txn = bankTransaction.toBrief()
    )
}

@JsonClass(generateAdapter = true)
data class RelatedPaymentDto(
    @Json(name = "payment_id") val paymentId: String = "",
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "invoice_status") val invoiceStatus: String? = null,
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "payment_status") val paymentStatus: String? = null
) {
    fun toDomain() = RelatedPayment(paymentId, invoiceId, invoiceCode, invoiceStatus, transferCode, paymentAmount, paymentStatus)
}

@JsonClass(generateAdapter = true)
data class SuggestionDto(
    @Json(name = "payment_id") val paymentId: String = "",
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "same_amount") val sameAmount: Boolean = false,
    @Json(name = "difference_bp") val differenceBp: Int = 0
) {
    fun toDomain() = PaymentSuggestion(paymentId, invoiceId, invoiceCode, transferCode, paymentAmount, createdAt, sameAmount, differenceBp)
}

@JsonClass(generateAdapter = true)
data class UserRefDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "display_name") val displayName: String? = null
)

@JsonClass(generateAdapter = true)
data class ResolutionDto(
    @Json(name = "action") val action: String? = null,
    @Json(name = "note") val note: String = "",
    @Json(name = "processed_at") val processedAt: String? = null,
    @Json(name = "processed_by") val processedBy: UserRefDto? = null
) {
    fun toDomain() = ResolutionInfo(
        action = ResolveAction.fromCode(action),
        note = note,
        processedAtIso = processedAt,
        processedByName = processedBy?.displayName?.takeIf { it.isNotBlank() }
    )
}

@JsonClass(generateAdapter = true)
data class ReconDetailDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "result") val result: String? = null,
    @Json(name = "discrepancy_reason") val discrepancyReason: String? = null,
    @Json(name = "processing_status") val processingStatus: String? = null,
    @Json(name = "reconciliation_time") val reconciliationTime: String? = null,
    @Json(name = "expected_amount") val expectedAmount: Long = 0L,
    @Json(name = "actual_amount") val actualAmount: Long = 0L,
    @Json(name = "difference_amount") val differenceAmount: Long = 0L,
    @Json(name = "bank_transaction") val bankTransaction: BankTxnBriefDto = BankTxnBriefDto(),
    @Json(name = "related_payment") val relatedPayment: RelatedPaymentDto? = null,
    @Json(name = "suggestions") val suggestions: List<SuggestionDto> = emptyList(),
    @Json(name = "allowed_actions") val allowedActions: List<String> = emptyList(),
    @Json(name = "resolution") val resolution: ResolutionDto? = null
) {
    fun toDomain() = ReconDetail(
        id = id,
        result = ReconResult.fromCode(result),
        discrepancyReason = discrepancyReason,
        status = ProcessingStatus.fromCode(processingStatus),
        reconciliationTimeIso = reconciliationTime,
        expectedAmount = expectedAmount,
        actualAmount = actualAmount,
        differenceAmount = differenceAmount,
        txn = bankTransaction.toFull(),
        relatedPayment = relatedPayment?.toDomain(),
        suggestions = suggestions.map { it.toDomain() },
        // Hành động lạ bị bỏ: không dựng nút cho việc chưa biết (nút CHỈ dựng theo allowed_actions đã hiểu).
        allowedActions = allowedActions.mapNotNull { ResolveAction.fromCode(it) },
        resolution = resolution?.toDomain()
    )
}

/** Thân POST resolve. Trường null không được gửi (Moshi bỏ qua null); backend cấm trường thừa (`extra = forbid`). */
@JsonClass(generateAdapter = true)
data class ResolveRequestDto(
    @Json(name = "action") val action: String,
    @Json(name = "payment_id") val paymentId: String? = null,
    @Json(name = "category_id") val categoryId: String? = null,
    @Json(name = "note") val note: String
)

@JsonClass(generateAdapter = true)
data class DashboardCountsByStatusDto(
    @Json(name = "unhandled") val unhandled: Int = 0,
    @Json(name = "resolved") val resolved: Int = 0,
    @Json(name = "ignored") val ignored: Int = 0
)

@JsonClass(generateAdapter = true)
data class DashboardPendingDto(
    @Json(name = "count") val count: Int = 0,
    @Json(name = "amount") val amount: Long = 0L
)

@JsonClass(generateAdapter = true)
data class DashboardUnverifiedDto(
    @Json(name = "count") val count: Int = 0,
    @Json(name = "grace_hours") val graceHours: Int = DEFAULT_GRACE_HOURS
)

@JsonClass(generateAdapter = true)
data class DashboardAccountDto(
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "account_status") val accountStatus: String? = null,
    @Json(name = "last_import_at") val lastImportAt: String? = null,
    @Json(name = "import_overdue") val importOverdue: Boolean = false,
    @Json(name = "book_balance") val bookBalance: Long = 0L,
    @Json(name = "statement_balance") val statementBalance: Long? = null,
    @Json(name = "statement_balance_at") val statementBalanceAt: String? = null,
    @Json(name = "difference") val difference: Long? = null
) {
    fun toDomain() = DashboardAccount(
        accountId = accountId,
        accountName = accountName,
        accountStatus = accountStatus,
        lastImportAtIso = lastImportAt,
        importOverdue = importOverdue,
        bookBalance = bookBalance,
        statementBalance = statementBalance,
        statementBalanceAtIso = statementBalanceAt,
        difference = difference
    )
}

@JsonClass(generateAdapter = true)
data class DashboardDto(
    @Json(name = "counts_by_result") val countsByResult: ResultCountsDto = ResultCountsDto(),
    @Json(name = "counts_by_status") val countsByStatus: DashboardCountsByStatusDto = DashboardCountsByStatusDto(),
    @Json(name = "pending") val pending: DashboardPendingDto = DashboardPendingDto(),
    @Json(name = "unverified_payments") val unverifiedPayments: DashboardUnverifiedDto = DashboardUnverifiedDto(),
    @Json(name = "import_warning_days") val importWarningDays: Int = DEFAULT_WARNING_DAYS,
    @Json(name = "accounts") val accounts: List<DashboardAccountDto> = emptyList()
) {
    fun toDomain() = ReconDashboard(
        counts = countsByResult.toDomain(),
        unhandledCount = countsByStatus.unhandled,
        pendingCount = pending.count,
        pendingAmount = pending.amount,
        unverifiedCount = unverifiedPayments.count,
        graceHours = unverifiedPayments.graceHours,
        importWarningDays = importWarningDays,
        accounts = accounts.map { it.toDomain() }
    )
}

private const val DEFAULT_GRACE_HOURS = 48
private const val DEFAULT_WARNING_DAYS = 7
