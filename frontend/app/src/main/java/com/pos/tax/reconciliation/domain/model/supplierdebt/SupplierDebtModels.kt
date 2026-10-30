package com.pos.tax.reconciliation.domain.model.supplierdebt

import com.pos.tax.reconciliation.domain.model.importreceipt.ImportSupplierRef

/** Trạng thái khoản nợ NCC theo máy chủ. */
enum class DebtStatus(val code: String) {
    UNPAID("UNPAID"), PARTIAL("PARTIAL"), PAID("PAID"), CANCELLED("CANCELLED"), UNKNOWN("");

    companion object {
        fun fromCode(code: String?): DebtStatus = entries.firstOrNull { it.code == code?.uppercase() } ?: UNKNOWN
    }
}

/** Phiếu nhập gốc của khoản nợ. */
data class DebtReceiptRef(
    val id: String,
    val receiptCode: String,
    val importTime: String?,
    val totalAmount: Long,
    val paidAmount: Long
)

data class SupplierDebt(
    val id: String,
    val supplier: ImportSupplierRef,
    val receipt: DebtReceiptRef,
    /** Số nợ ban đầu (đồng). */
    val totalAmount: Long,
    /** Đã trả qua các đợt trả nợ (đồng). */
    val paidAmount: Long,
    val remainAmount: Long,
    /** yyyy-MM-dd; có thể không có. */
    val dueDate: String?,
    val status: DebtStatus,
    val isOverdue: Boolean,
    val overdueDays: Int,
    val note: String?,
    val createdAt: String?
) {
    /** Còn nợ và chưa bị hủy: được phép trả thêm. */
    val canPay: Boolean get() = remainAmount > 0L && (status == DebtStatus.UNPAID || status == DebtStatus.PARTIAL)
}

data class DebtPayment(
    val id: String,
    val debtId: String,
    val amount: Long,
    val accountName: String,
    val accountType: String,
    /** CASH hoặc BANK_TRANSFER. */
    val paymentMethod: String,
    val paymentTime: String?,
    val note: String?
)

data class SupplierDebtDetail(val debt: SupplierDebt, val payments: List<DebtPayment>)

data class DebtPaymentResult(val payment: DebtPayment, val debt: SupplierDebt)

data class TopSupplierDebt(
    val supplierId: String,
    val name: String,
    val remainAmount: Long,
    val overdueAmount: Long,
    val debtCount: Int
)

data class DebtSummary(
    val totalRemain: Long,
    val overdueRemain: Long,
    val openDebtCount: Int,
    val overdueDebtCount: Int,
    val supplierCount: Int,
    val topSuppliers: List<TopSupplierDebt>
)

/** Tài khoản chi trả nợ (không kèm số dư). */
data class DebtPayAccount(
    val id: String,
    val name: String,
    val accountType: String,
    val bankName: String?
)

data class SupplierDebtFilter(
    val supplierId: String? = null,
    val status: DebtStatus? = null,
    val overdue: Boolean? = null
)

/**
 * Một đợt trả nợ. [id] sinh một lần và giữ nguyên khi gửi lại sau lỗi mạng để máy chủ không trừ tiền hai lần;
 * đổi số tiền / tài khoản / ghi chú thì phải sinh [id] mới (cùng id khác nội dung bị 409 DUPLICATE_REQUEST).
 */
data class PayDebtParams(
    val id: String,
    val debtId: String,
    val amount: Long,
    val accountId: String,
    val note: String?
)
