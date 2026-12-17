package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceOutbox
import com.pos.tax.reconciliation.domain.model.tax.EinvoicePage
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MissingEinvoice
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.domain.model.tax.MissingReport
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus
import com.pos.tax.reconciliation.domain.model.tax.RetryAction
import com.pos.tax.reconciliation.domain.model.tax.SepaySetup
import com.pos.tax.reconciliation.domain.model.tax.SetupStatus
import com.pos.tax.reconciliation.domain.model.tax.SuspendedReason
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Hóa đơn điện tử (`/tax/einvoices`). Tiền là số nguyên VNĐ (âm với hóa đơn điều chỉnh). Mọi trường có thể null đều khai báo
 * null; mã lạ của `status`, `kind` không làm vỡ phần đọc (xem `fromCode`). Nội dung phản hồi không được ghi ra log.
 */
@JsonClass(generateAdapter = true)
data class EinvoiceDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String? = null,
    @Json(name = "kind") val kind: String = "",
    @Json(name = "return_order_id") val returnOrderId: String? = null,
    @Json(name = "original_id") val originalId: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "amount_total") val amountTotal: Long = 0,
    @Json(name = "vat_reduction_noted") val vatReductionNoted: Boolean = false,
    @Json(name = "series") val series: String? = null,
    @Json(name = "number") val number: Long? = null,
    @Json(name = "tax_authority_code") val taxAuthorityCode: String? = null,
    @Json(name = "provider_ref") val providerRef: String? = null,
    @Json(name = "issued_at") val issuedAt: String? = null,
    @Json(name = "error_code") val errorCode: String? = null,
    @Json(name = "error_message") val errorMessage: String? = null,
    @Json(name = "first_failed_at") val firstFailedAt: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "attempt") val attempt: Int = 0,
    @Json(name = "next_attempt_at") val nextAttemptAt: String? = null,
    @Json(name = "outbox_state") val outboxState: String? = null,
    @Json(name = "last_error") val lastError: String? = null,
    @Json(name = "needs_adjustment") val needsAdjustment: Boolean = false,
    @Json(name = "warning") val warning: String? = null,
    @Json(name = "provider_code") val providerCode: String = "",
    @Json(name = "is_simulated") val isSimulated: Boolean = false,
    @Json(name = "files_available") val filesAvailable: Boolean = false
) {
    fun toDomain() = Einvoice(
        id = id, invoiceId = invoiceId, invoiceCode = invoiceCode?.takeIf { it.isNotBlank() },
        kind = EinvoiceKind.fromCode(kind), kindCode = kind,
        returnOrderId = returnOrderId, originalId = originalId,
        status = EinvoiceDocStatus.fromCode(status), statusCode = status,
        amountTotal = amountTotal, vatReductionNoted = vatReductionNoted,
        series = series?.takeIf { it.isNotBlank() }, number = number,
        taxAuthorityCode = taxAuthorityCode?.takeIf { it.isNotBlank() }, providerRef = providerRef?.takeIf { it.isNotBlank() },
        issuedAt = issuedAt, errorCode = errorCode, errorMessage = errorMessage, firstFailedAt = firstFailedAt,
        createdAt = createdAt, attempt = attempt, nextAttemptAt = nextAttemptAt, outboxState = outboxState,
        lastError = lastError, needsAdjustment = needsAdjustment, warning = warning,
        providerCode = providerCode, isSimulated = isSimulated, filesAvailable = filesAvailable
    )
}

@JsonClass(generateAdapter = true)
data class EinvoicePageDto(
    @Json(name = "items") val items: List<EinvoiceDto> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null
) {
    fun toDomain() = EinvoicePage(items.map { it.toDomain() }, nextCursor)
}

@JsonClass(generateAdapter = true)
data class OutboxDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "operation") val operation: String = "",
    @Json(name = "state") val state: String = "",
    @Json(name = "attempt") val attempt: Int = 0,
    @Json(name = "next_attempt_at") val nextAttemptAt: String? = null,
    @Json(name = "last_error") val lastError: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = EinvoiceOutbox(id, operation, state, attempt, nextAttemptAt, lastError, createdAt)
}

/** Chi tiết = các trường của [EinvoiceDto] cộng `outbox[]`; đọc hai lần từ cùng một JSON. */
@JsonClass(generateAdapter = true)
data class EinvoiceDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String? = null,
    @Json(name = "kind") val kind: String = "",
    @Json(name = "return_order_id") val returnOrderId: String? = null,
    @Json(name = "original_id") val originalId: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "amount_total") val amountTotal: Long = 0,
    @Json(name = "vat_reduction_noted") val vatReductionNoted: Boolean = false,
    @Json(name = "series") val series: String? = null,
    @Json(name = "number") val number: Long? = null,
    @Json(name = "tax_authority_code") val taxAuthorityCode: String? = null,
    @Json(name = "provider_ref") val providerRef: String? = null,
    @Json(name = "issued_at") val issuedAt: String? = null,
    @Json(name = "error_code") val errorCode: String? = null,
    @Json(name = "error_message") val errorMessage: String? = null,
    @Json(name = "first_failed_at") val firstFailedAt: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "attempt") val attempt: Int = 0,
    @Json(name = "next_attempt_at") val nextAttemptAt: String? = null,
    @Json(name = "outbox_state") val outboxState: String? = null,
    @Json(name = "last_error") val lastError: String? = null,
    @Json(name = "needs_adjustment") val needsAdjustment: Boolean = false,
    @Json(name = "warning") val warning: String? = null,
    @Json(name = "provider_code") val providerCode: String = "",
    @Json(name = "is_simulated") val isSimulated: Boolean = false,
    @Json(name = "files_available") val filesAvailable: Boolean = false,
    @Json(name = "outbox") val outbox: List<OutboxDto> = emptyList(),
    @Json(name = "buyer") val buyer: EinvoiceBuyerDto? = null
) {
    fun toDomain() = EinvoiceDetail(
        einvoice = EinvoiceDto(
            id, invoiceId, invoiceCode, kind, returnOrderId, originalId, status, amountTotal, vatReductionNoted, series, number,
            taxAuthorityCode, providerRef, issuedAt, errorCode, errorMessage, firstFailedAt, createdAt, attempt, nextAttemptAt,
            outboxState, lastError, needsAdjustment, warning, providerCode, isSimulated, filesAvailable
        ).toDomain(),
        // Lịch sử hiển thị tăng dần theo thời gian tạo; máy chủ có thể trả thứ tự khác.
        outbox = outbox.map { it.toDomain() }.sortedBy { it.createdAt.orEmpty() },
        buyer = buyer?.toDomain()
    )
}

/** Buyer block of an e-invoice, sent with a replacement or an info adjustment and returned in the detail. */
@JsonClass(generateAdapter = true)
data class EinvoiceBuyerDto(
    @Json(name = "type") val type: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "contact_name") val contactName: String? = null,
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "phone") val phone: String? = null
) {
    fun toDomain(): BuyerParams? = name?.takeIf { it.isNotBlank() }?.let {
        BuyerParams(type ?: "company", it, taxCode, address, email, contactName, phone)
    }
}

/** Body of `POST /tax/einvoices/{id}/replace`; [id] is the UUIDv7 of the new e-invoice (idempotency key). */
@JsonClass(generateAdapter = true)
data class ReplaceEinvoiceRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "buyer") val buyer: EinvoiceBuyerDto? = null
)

/** Body of `POST /tax/einvoices/{id}/adjust-info`; [id] is the UUIDv7 of the new e-invoice, [buyer] the whole corrected block. */
@JsonClass(generateAdapter = true)
data class AdjustInfoRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "buyer") val buyer: EinvoiceBuyerDto,
    @Json(name = "note") val note: String
)

@JsonClass(generateAdapter = true)
data class RetryDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "action") val action: String = ""
) {
    fun toAction() = RetryAction.fromCode(action)
}

@JsonClass(generateAdapter = true)
data class RegistrationDto(
    @Json(name = "provider_code") val providerCode: String = "",
    @Json(name = "registration_status") val registrationStatus: String = "",
    @Json(name = "registered_at") val registeredAt: String? = null,
    @Json(name = "registration_ref") val registrationRef: String? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "tax_code_present") val taxCodePresent: Boolean = false,
    @Json(name = "einvoice_status") val einvoiceStatus: String? = null,
    @Json(name = "einvoice_deadline") val einvoiceDeadline: String? = null,
    @Json(name = "overdue") val overdue: Boolean = false,
    @Json(name = "setup_status") val setupStatus: String = "",
    @Json(name = "suspended_reason") val suspendedReason: String? = null,
    @Json(name = "suspended_at") val suspendedAt: String? = null,
    @Json(name = "credentials_saved") val credentialsSaved: Boolean = false,
    @Json(name = "client_id_masked") val clientIdMasked: String? = null,
    @Json(name = "provider_account_id") val providerAccountId: String? = null,
    @Json(name = "template_code") val templateCode: String? = null,
    @Json(name = "invoice_series") val invoiceSeries: String? = null,
    @Json(name = "seller_store_xid") val sellerStoreXid: String? = null,
    @Json(name = "setup_url") val setupUrl: String? = null,
    @Json(name = "accounts") val accounts: List<ProviderAccountDto> = emptyList()
) {
    /** Không đưa `registration_ref` vào model: là mã nhà cung cấp, không cần hiển thị và không được ghi log. */
    fun toDomain() = EinvoiceRegistration(
        providerCode = providerCode,
        status = RegistrationStatus.fromCode(registrationStatus),
        registeredAt = registeredAt,
        message = message?.takeIf { it.isNotBlank() },
        taxCodePresent = taxCodePresent,
        obligation = einvoiceStatus?.let { EinvoiceStatus.fromCode(it) },
        deadline = VnDate.parse(einvoiceDeadline),
        overdue = overdue,
        setup = SepaySetup(
            // Thiếu hoặc mã lạ coi như chưa kết nối (bản MOCK, máy chủ cũ); không đoán trạng thái.
            status = if (setupStatus.isBlank()) SetupStatus.NOT_CONNECTED else SetupStatus.fromCode(setupStatus),
            suspendedReason = suspendedReason?.let { SuspendedReason.fromCode(it) },
            suspendedAt = suspendedAt, credentialsSaved = credentialsSaved,
            clientIdMasked = clientIdMasked?.takeIf { it.isNotBlank() },
            providerAccountId = providerAccountId, templateCode = templateCode, invoiceSeries = invoiceSeries,
            sellerStoreXid = sellerStoreXid, setupUrl = setupUrl?.takeIf { it.isNotBlank() },
            accounts = accounts.map { it.toDomain() }
        )
    )
}

@JsonClass(generateAdapter = true)
data class MissingItemDto(
    @Json(name = "invoice_id") val invoiceId: String = "",
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "payment_amount") val paymentAmount: Long = 0,
    @Json(name = "einvoice_id") val einvoiceId: String? = null,
    @Json(name = "reason") val reason: String = "",
    @Json(name = "error_message") val errorMessage: String? = null,
    @Json(name = "attempt") val attempt: Int = 0,
    @Json(name = "warning") val warning: String? = null
) {
    fun toDomain() = MissingEinvoice(
        invoiceId = invoiceId, invoiceCode = invoiceCode, completedAt = completedAt, paymentAmount = paymentAmount,
        einvoiceId = einvoiceId, reason = MissingReason.fromCode(reason), reasonCode = reason,
        errorMessage = errorMessage, attempt = attempt
    )
}

@JsonClass(generateAdapter = true)
data class MissingDto(
    @Json(name = "einvoice_status") val einvoiceStatus: String? = null,
    @Json(name = "count") val count: Int = 0,
    @Json(name = "truncated") val truncated: Boolean = false,
    @Json(name = "items") val items: List<MissingItemDto> = emptyList(),
    @Json(name = "before_registration_count") val beforeRegistrationCount: Int = 0,
    @Json(name = "registered_since") val registeredSince: String? = null
) {
    fun toDomain() = MissingReport(
        obligation = einvoiceStatus?.let { EinvoiceStatus.fromCode(it) },
        count = count, truncated = truncated, items = items.map { it.toDomain() },
        beforeRegistration = beforeRegistrationCount, registeredSince = registeredSince
    )
}
