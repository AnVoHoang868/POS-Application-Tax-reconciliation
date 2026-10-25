package com.pos.tax.reconciliation.domain.model.pos

/** Dữ liệu biên lai có cấu trúc do máy chủ trả; ứng dụng tự vẽ thành ảnh/PDF (M5-R13). */
data class Receipt(
    val storeName: String,
    val storePhone: String?,
    val storeAddress: String?,
    val storeTaxCode: String?,
    val invoiceCode: String,
    val status: InvoiceStatus,
    val createdTime: String?,
    val completedAt: String?,
    val cashierName: String?,
    val customerName: String?,
    val lines: List<ReceiptLine>,
    val totalAmount: Long,
    val voucherDiscountAmount: Long,
    val manualDiscountAmount: Long,
    val loyaltyDiscountAmount: Long,
    val discountAmount: Long,
    val paymentAmount: Long,
    val paidAmount: Long,
    val payments: List<ReceiptPayment>,
    val footer: String?
)

data class ReceiptLine(
    val lineNo: Int,
    val lineType: InvoiceLineType,
    val productName: String,
    val sku: String,
    val unit: String?,
    val quantity: Double,
    val sellingPrice: Long,
    val discountAmount: Long,
    val amount: Long,
    val serial: String?,
    val warrantyEndDate: String?
)

data class ReceiptPayment(
    val method: PaymentMethod,
    val accountName: String,
    val amount: Long,
    val tenderedAmount: Long?,
    val changeAmount: Long?,
    val status: PaymentStatus
)
