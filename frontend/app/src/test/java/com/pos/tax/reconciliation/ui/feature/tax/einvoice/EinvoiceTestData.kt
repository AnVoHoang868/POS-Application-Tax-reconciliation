package com.pos.tax.reconciliation.ui.feature.tax.einvoice

import com.pos.tax.reconciliation.domain.model.pos.BuyerParams
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.Einvoice
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDetail
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceDocStatus
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceKind
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceOutbox
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceRegistration
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.MissingEinvoice
import com.pos.tax.reconciliation.domain.model.tax.MissingReason
import com.pos.tax.reconciliation.domain.model.tax.MissingReport
import com.pos.tax.reconciliation.domain.model.tax.OutboxState
import com.pos.tax.reconciliation.domain.model.tax.RegistrationStatus

/** Hóa đơn điện tử mẫu: mặc định là hóa đơn gốc đang chờ, đã thử 1 lần, đang có lượt gửi PENDING. */
fun einvoice(
    id: String = "e1",
    status: EinvoiceDocStatus = EinvoiceDocStatus.PENDING,
    kind: EinvoiceKind = EinvoiceKind.ORIGINAL,
    amount: Long = 150_000,
    attempt: Int = 1,
    nextAttemptAt: String? = "2026-10-28T04:00:00Z",
    outboxState: String? = OutboxState.PENDING,
    warning: String? = null,
    originalId: String? = null,
    returnOrderId: String? = null,
    needsAdjustment: Boolean = false,
    invoiceCode: String? = "HD-001"
) = Einvoice(
    id = id, invoiceId = "inv-$id", invoiceCode = invoiceCode, kind = kind, kindCode = kind.code, returnOrderId = returnOrderId,
    originalId = originalId, status = status, statusCode = status.code, amountTotal = amount, vatReductionNoted = false,
    series = if (status == EinvoiceDocStatus.ISSUED) "C26TAA" else null, number = if (status == EinvoiceDocStatus.ISSUED) 12L else null,
    taxAuthorityCode = null, providerRef = null, issuedAt = null, errorCode = null, errorMessage = null, firstFailedAt = null,
    createdAt = "2026-10-27T03:00:00Z", attempt = attempt, nextAttemptAt = nextAttemptAt, outboxState = outboxState,
    lastError = null, needsAdjustment = needsAdjustment, warning = warning
)

fun outbox(id: String, createdAt: String, state: String = "DONE", attempt: Int = 1) =
    EinvoiceOutbox(id, "ISSUE", state, attempt, createdAt, null, createdAt)

fun einvoiceDetail(e: Einvoice = einvoice(), outbox: List<EinvoiceOutbox> = emptyList(), buyer: BuyerParams? = null) =
    EinvoiceDetail(e, outbox, buyer)

fun registration(
    status: RegistrationStatus = RegistrationStatus.NONE,
    obligation: EinvoiceStatus? = EinvoiceStatus.REQUIRED_PENDING_REGISTRATION,
    overdue: Boolean = false,
    taxCode: Boolean = true,
    deadline: VnDate? = VnDate(2027, 1, 30),
    message: String? = null
) = EinvoiceRegistration("MOCK", status, null, message, taxCode, obligation, deadline, overdue)

fun missingItem(
    id: String = "i1",
    reason: MissingReason = MissingReason.NO_EINVOICE,
    einvoiceId: String? = null
) = MissingEinvoice(id, "HD-$id", "2026-10-20T03:00:00Z", 200_000, einvoiceId, reason, reason.code, null, 0)

fun missingReport(items: List<MissingEinvoice> = listOf(missingItem()), truncated: Boolean = false, count: Int = items.size) =
    MissingReport(EinvoiceStatus.REGISTERED, count, truncated, items)
