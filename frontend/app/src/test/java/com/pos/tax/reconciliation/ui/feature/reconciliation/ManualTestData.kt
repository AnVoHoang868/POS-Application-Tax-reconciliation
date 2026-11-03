package com.pos.tax.reconciliation.ui.feature.reconciliation

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualReconBrief
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnType
import com.pos.tax.reconciliation.domain.model.reconciliation.ProcessingStatus
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPayment

/** Dữ liệu thử là bịa (không dùng sao kê hay tài khoản thật). */
fun bankAccount(
    id: String = "acc-1",
    name: String = "MB Bank chính",
    number: String? = "0123456789"
) = Account(
    id = id, storeId = "store-1", name = name, accountType = AccountType.BANK, bankCode = "MB", bankName = "MB Bank",
    accountNumber = number, accountHolderName = "CUA HANG THU", branch = null, initialBalance = 0L, currentBalance = 0L,
    currency = "VND", isDefault = false, status = AccountStatus.ACTIVE, createdAt = "2026-01-01T00:00:00Z", updatedAt = null
)

fun unverifiedPayment(
    id: String = "pay-1",
    invoiceCode: String = "HD-0001",
    amount: Long = 279_000L,
    overdueHours: Int = 6,
    confirmedBy: String? = "Lan"
) = UnverifiedPayment(
    paymentId = id, invoiceId = "inv-$id", invoiceCode = invoiceCode, transferCode = "PTK7M2Q9XR", paymentAmount = amount,
    accountId = "acc-1", accountName = "MB Bank chính", confirmedAtIso = "2026-10-30T09:00:00+07:00",
    confirmedByName = confirmedBy, overdueHours = overdueHours
)

fun manualResult(
    type: ManualTxnType = ManualTxnType.CREDIT,
    result: ReconResult? = ReconResult.MATCHED,
    status: ProcessingStatus = ProcessingStatus.RESOLVED,
    replayed: Boolean = false,
    amount: Long = 279_000L
) = ManualTxnResult(
    id = "txn-1", accountName = "MB Bank chính", amount = amount, type = type,
    transactionTimeIso = "2026-11-03T05:00:00+07:00", replayed = replayed,
    reconciliation = result?.let { ManualReconBrief(id = "rec-1", result = it, discrepancyReason = null, status = status) }
)
