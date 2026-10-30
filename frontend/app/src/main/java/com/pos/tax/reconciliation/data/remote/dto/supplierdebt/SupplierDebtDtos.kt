package com.pos.tax.reconciliation.data.remote.dto.supplierdebt

import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportSupplierRefDto
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayment
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPaymentResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtReceiptRef
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail
import com.pos.tax.reconciliation.domain.model.supplierdebt.TopSupplierDebt
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DebtReceiptDto(
    @Json(name = "id") val id: String,
    @Json(name = "receipt_code") val receiptCode: String = "",
    @Json(name = "import_time") val importTime: String? = null,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L
) {
    fun toDomain() = DebtReceiptRef(id, receiptCode, importTime, totalAmount, paidAmount)
}

@JsonClass(generateAdapter = true)
data class SupplierDebtDto(
    @Json(name = "id") val id: String,
    @Json(name = "supplier") val supplier: ImportSupplierRefDto,
    @Json(name = "import_receipt") val importReceipt: DebtReceiptDto,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "remain_amount") val remainAmount: Long = 0L,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "is_overdue") val isOverdue: Boolean = false,
    @Json(name = "overdue_days") val overdueDays: Int = 0,
    @Json(name = "note") val note: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
) {
    fun toDomain() = SupplierDebt(
        id = id, supplier = supplier.toDomain(), receipt = importReceipt.toDomain(),
        totalAmount = totalAmount, paidAmount = paidAmount, remainAmount = remainAmount,
        dueDate = dueDate, status = DebtStatus.fromCode(status), isOverdue = isOverdue,
        overdueDays = overdueDays, note = note, createdAt = createdAt
    )
}

@JsonClass(generateAdapter = true)
data class PaymentAccountBriefDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String = "",
    @Json(name = "account_type") val accountType: String = ""
)

@JsonClass(generateAdapter = true)
data class DebtPaymentDto(
    @Json(name = "id") val id: String,
    @Json(name = "debt_id") val debtId: String,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "account") val account: PaymentAccountBriefDto,
    @Json(name = "payment_method") val paymentMethod: String = "",
    @Json(name = "payment_time") val paymentTime: String? = null,
    @Json(name = "note") val note: String? = null
) {
    fun toDomain() = DebtPayment(
        id = id, debtId = debtId, amount = amount, accountName = account.name,
        accountType = account.accountType, paymentMethod = paymentMethod,
        paymentTime = paymentTime, note = note
    )
}

@JsonClass(generateAdapter = true)
data class SupplierDebtDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "supplier") val supplier: ImportSupplierRefDto,
    @Json(name = "import_receipt") val importReceipt: DebtReceiptDto,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "remain_amount") val remainAmount: Long = 0L,
    @Json(name = "due_date") val dueDate: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "is_overdue") val isOverdue: Boolean = false,
    @Json(name = "overdue_days") val overdueDays: Int = 0,
    @Json(name = "note") val note: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "payments") val payments: List<DebtPaymentDto> = emptyList()
) {
    fun toDomain() = SupplierDebtDetail(
        debt = SupplierDebtDto(
            id, supplier, importReceipt, totalAmount, paidAmount, remainAmount, dueDate, status,
            isOverdue, overdueDays, note, createdAt
        ).toDomain(),
        payments = payments.map { it.toDomain() }
    )
}

@JsonClass(generateAdapter = true)
data class DebtPaymentResultDto(
    @Json(name = "payment") val payment: DebtPaymentDto,
    @Json(name = "debt") val debt: SupplierDebtDto
) {
    fun toDomain() = DebtPaymentResult(payment.toDomain(), debt.toDomain())
}

@JsonClass(generateAdapter = true)
data class TopSupplierDebtDto(
    @Json(name = "supplier_id") val supplierId: String,
    @Json(name = "name") val name: String = "",
    @Json(name = "remain_amount") val remainAmount: Long = 0L,
    @Json(name = "overdue_amount") val overdueAmount: Long = 0L,
    @Json(name = "debt_count") val debtCount: Int = 0
) {
    fun toDomain() = TopSupplierDebt(supplierId, name, remainAmount, overdueAmount, debtCount)
}

@JsonClass(generateAdapter = true)
data class DebtSummaryDto(
    @Json(name = "total_remain") val totalRemain: Long = 0L,
    @Json(name = "overdue_remain") val overdueRemain: Long = 0L,
    @Json(name = "open_debt_count") val openDebtCount: Int = 0,
    @Json(name = "overdue_debt_count") val overdueDebtCount: Int = 0,
    @Json(name = "supplier_count") val supplierCount: Int = 0,
    @Json(name = "top_suppliers") val topSuppliers: List<TopSupplierDebtDto> = emptyList()
) {
    fun toDomain() = DebtSummary(
        totalRemain, overdueRemain, openDebtCount, overdueDebtCount, supplierCount,
        topSuppliers.map { it.toDomain() }
    )
}

@JsonClass(generateAdapter = true)
data class DebtPayAccountDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String = "",
    @Json(name = "account_type") val accountType: String = "",
    @Json(name = "bank_name") val bankName: String? = null
) {
    fun toDomain() = DebtPayAccount(id, name, accountType, bankName)
}

/** POST /supplier-debts/{id}/payments. */
@JsonClass(generateAdapter = true)
data class DebtPayRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "amount") val amount: Long,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "note") val note: String? = null
)
