package com.pos.tax.reconciliation.data.remote.dto.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.ManualReconBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/*
 * Hợp đồng JSON của GET /reconciliation/unverified-payments và POST /bank-transactions (m10-spec 7.6.2, 7.6.8; backend
 * schemas.py UnverifiedPage, ManualTxnRequest, ManualTxnResponse). snake_case, chịu trường lạ và trường thiếu.
 */

@JsonClass(generateAdapter = true)
data class UnverifiedItemDto(
    @Json(name = "payment_id") val paymentId: String = "",
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "account_id") val accountId: String = "",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "confirmed_at") val confirmedAt: String? = null,
    @Json(name = "confirmed_by") val confirmedBy: UserRefDto? = null,
    @Json(name = "overdue_hours") val overdueHours: Int = 0
) {
    fun toDomain() = UnverifiedPayment(
        paymentId = paymentId,
        invoiceId = invoiceId,
        invoiceCode = invoiceCode,
        transferCode = transferCode?.takeIf { it.isNotBlank() },
        paymentAmount = paymentAmount,
        accountId = accountId,
        accountName = accountName,
        confirmedAtIso = confirmedAt,
        confirmedByName = confirmedBy?.displayName?.takeIf { it.isNotBlank() },
        overdueHours = overdueHours.coerceAtLeast(0)
    )
}

/** Khung phân trang mở rộng của 7.6.8: `{grace_hours, items, next_cursor, total}`. */
@JsonClass(generateAdapter = true)
data class UnverifiedPageDto(
    @Json(name = "grace_hours") val graceHours: Int = DEFAULT_GRACE_HOURS_VALUE,
    @Json(name = "items") val items: List<UnverifiedItemDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null
) {
    fun toDomain() = UnverifiedPage(
        graceHours = graceHours.takeIf { it >= 1 } ?: DEFAULT_GRACE_HOURS_VALUE,
        items = items.map { it.toDomain() },
        nextCursor = nextCursor
    )
}

private const val DEFAULT_GRACE_HOURS_VALUE = 48

/**
 * Thân POST /bank-transactions. Trường null không được gửi (Moshi bỏ qua null); backend cấm trường thừa. `amount` là số
 * nguyên (Long), không bao giờ là chuỗi hay số thập phân. Không có `store_id`.
 */
@JsonClass(generateAdapter = true)
data class ManualTxnRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "transaction_time") val transactionTime: String,
    @Json(name = "amount") val amount: Long,
    @Json(name = "transaction_type") val transactionType: String,
    @Json(name = "description") val description: String? = null,
    @Json(name = "source_transaction_id") val sourceTransactionId: String? = null,
    @Json(name = "counterparty_name") val counterpartyName: String? = null,
    @Json(name = "counterparty_account") val counterpartyAccount: String? = null
)

@JsonClass(generateAdapter = true)
data class ReconBriefDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "result") val result: String? = null,
    @Json(name = "discrepancy_reason") val discrepancyReason: String? = null,
    @Json(name = "processing_status") val processingStatus: String? = null
) {
    fun toDomain() = ManualReconBrief(
        id = id,
        result = ReconResult.fromCode(result),
        discrepancyReason = discrepancyReason,
        status = ProcessingStatus.fromCode(processingStatus)
    )
}

/** Phản hồi 201 (mới) hoặc 200 (gửi lại, `replayed = true`). `reconciliation` là null với tiền ra. */
@JsonClass(generateAdapter = true)
data class ManualTxnResponseDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "transaction_time") val transactionTime: String? = null,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "transaction_type") val transactionType: String? = null,
    @Json(name = "reconciliation") val reconciliation: ReconBriefDto? = null,
    @Json(name = "replayed") val replayed: Boolean = false
) {
    fun toDomain() = ManualTxnResult(
        id = id,
        accountName = accountName,
        amount = amount,
        type = if (transactionType.equals(ManualTxnType.DEBIT.code, ignoreCase = true)) ManualTxnType.DEBIT else ManualTxnType.CREDIT,
        transactionTimeIso = transactionTime,
        replayed = replayed,
        reconciliation = reconciliation?.toDomain()
    )
}
