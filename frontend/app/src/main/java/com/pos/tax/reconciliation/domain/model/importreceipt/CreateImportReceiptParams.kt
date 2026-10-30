package com.pos.tax.reconciliation.domain.model.importreceipt

/**
 * Lập phiếu nhập kho. [id] là UUIDv7 sinh một lần ở ViewModel: gửi lại cùng id và cùng nội dung
 * thì máy chủ trả phiếu cũ, không nhập lần hai.
 */
data class CreateImportReceiptParams(
    val id: String,
    val supplierId: String,
    /** ISO-8601 có múi giờ; null = lúc lưu. Không ở tương lai, lùi tối đa 30 ngày. */
    val importTime: String?,
    val lines: List<ImportLineParams>,
    /** Số tiền trả ngay, 0 đến tổng tiền. */
    val paidAmount: Long,
    /** Bắt buộc khi [paidAmount] > 0. */
    val accountId: String?,
    /** Hạn trả phần còn nợ, dạng yyyy-MM-dd. */
    val dueDate: String?,
    val note: String?
) {
    val totalAmount: Long get() = lines.sumOf { it.amount }
    val debtAmount: Long get() = (totalAmount - paidAmount).coerceAtLeast(0L)
}
