package com.pos.tax.reconciliation.ui.feature.imports

import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.account.AccountType
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptStatus
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportSupplierRef
import com.pos.tax.reconciliation.domain.model.supplier.Supplier

fun sampleSupplier(id: String = "sup-1", name: String = "Công ty An Phát", debt: Long = 0L) = Supplier(
    id = id,
    name = name,
    phone = "0281234567",
    email = null,
    address = null,
    note = null,
    currentDebt = debt,
    isActive = true,
    createdAt = null
)

fun sampleReceipt(
    id: String = "r1",
    code: String = "PN-0001",
    status: ImportReceiptStatus = ImportReceiptStatus.COMPLETED,
    total: Long = 100_000L,
    paid: Long = 100_000L
) = ImportReceipt(
    id = id,
    receiptCode = code,
    supplier = ImportSupplierRef("sup-1", "Công ty An Phát"),
    importTime = "2026-10-20T10:00:00+07:00",
    totalAmount = total,
    paidAmount = paid,
    debtAmount = total - paid,
    debtRemainAmount = if (status == ImportReceiptStatus.CANCELLED) 0L else total - paid,
    debtStatus = if (total - paid > 0) "UNPAID" else null,
    accountId = if (paid > 0) "acc1" else null,
    supplierDebtId = null,
    status = status,
    note = null,
    createdAt = null,
    cancelledAt = null,
    cancelReason = null
)

fun sampleReceiptDetail(receipt: ImportReceipt = sampleReceipt()) =
    ImportReceiptDetail(receipt = receipt, lines = emptyList(), debt = null)

fun sampleAccount(
    id: String = "acc1",
    balance: Long = 1_000_000L,
    allowNegative: Boolean = false,
    isDefault: Boolean = false,
    status: AccountStatus = AccountStatus.ACTIVE
) = Account(
    id = id,
    storeId = "s1",
    name = "Tài khoản $id",
    accountType = AccountType.CASH,
    bankName = null,
    accountNumber = null,
    accountHolderName = null,
    branch = null,
    initialBalance = balance,
    currentBalance = balance,
    allowNegative = allowNegative,
    currency = "VND",
    isDefault = isDefault,
    status = status,
    createdAt = "2026-01-01T00:00:00+07:00",
    updatedAt = null
)
