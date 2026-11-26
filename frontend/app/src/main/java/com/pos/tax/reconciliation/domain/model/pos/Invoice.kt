package com.pos.tax.reconciliation.domain.model.pos

/** Dòng hóa đơn. Combo: dòng cha chỉ để hiển thị, dòng con mang doanh thu (M5-R3). */
data class InvoiceLine(
    val id: String,
    val lineNo: Int,
    val lineType: InvoiceLineType,
    val parentId: String?,
    val productId: String,
    val productName: String,
    val sku: String,
    val unit: String?,
    val quantity: Double,
    val listPrice: Long,
    val sellingPrice: Long,
    val discountAmount: Long,
    /** Thành tiền sau giảm. */
    val amount: Long,
    val serial: String?,
    val warrantyEndDate: String?,
    val returnedQuantity: Double
)

data class InvoicePayment(
    val id: String,
    val method: PaymentMethod,
    val accountId: String,
    val accountName: String,
    /** Số tính vào hóa đơn (đã trừ tiền thừa với tiền mặt). */
    val amount: Long,
    val tenderedAmount: Long?,
    val changeAmount: Long?,
    val status: PaymentStatus,
    val expiresAt: String?,
    val transferCode: String?,
    val qrPayload: String?,
    val bankCode: String?,
    val accountNumber: String?,
    val accountHolder: String?,
    val transferContent: String?
) {
    val isPendingTransfer: Boolean get() = status == PaymentStatus.PENDING && method.isTransfer
}

data class InvoiceSummary(
    val id: String,
    val code: String,
    val status: InvoiceStatus,
    val createdByName: String?,
    val customerName: String?,
    val totalAmount: Long,
    val discountAmount: Long,
    val paymentAmount: Long,
    val paidAmount: Long,
    val createdTime: String?,
    val completedAt: String?,
    val pendingExpiresAt: String?
)

data class Invoice(
    val summary: InvoiceSummary,
    val voucherCode: String?,
    val voucherDiscountAmount: Long,
    val manualDiscountAmount: Long,
    val loyaltyDiscountAmount: Long,
    val remainingAmount: Long,
    val loyaltyPointsEarned: Int,
    val loyaltyPointsRedeemed: Int,
    val cancelReason: String?,
    val note: String?,
    val lines: List<InvoiceLine>,
    val payments: List<InvoicePayment>
) {
    val id: String get() = summary.id
    val status: InvoiceStatus get() = summary.status

    /** Các khoản đang chờ chuyển khoản (kèm QR). */
    val pendingTransfers: List<InvoicePayment> get() = payments.filter { it.isPendingTransfer }

    /** Khoản tiền mặt khách đưa dư: lấy từ khoản tiền mặt đã ghi nhận. */
    val changeAmount: Long get() = payments.filter { it.status == PaymentStatus.CONFIRMED }.sumOf { it.changeAmount ?: 0L }
}

data class InvoiceFilter(
    val query: String = "",
    val status: InvoiceStatus? = null,
    /** YYYY-MM-DD theo giờ Việt Nam. */
    val fromDate: String? = null,
    val toDate: String? = null,
    /** Only invoices that sold this product (reports drill-down). */
    val productId: String? = null,
    /** Payment method code such as `CASH` (same values as `/reports/revenue`); null = any. */
    val paymentMethod: String? = null,
    /** `completed` = from/to and ordering by completion day; null = server default (creation day). */
    val dateBasis: String? = null
)

/** Tài khoản nhận tiền cho STAFF: chỉ tên và loại, không có số dư. */
data class PaymentOption(
    val id: String,
    val name: String,
    val accountType: String,
    val bankName: String?,
    val supportsQr: Boolean,
    val methods: List<PaymentMethod>
)
