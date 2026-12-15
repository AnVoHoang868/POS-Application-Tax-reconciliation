package com.pos.tax.reconciliation.data.remote.dto.pos

import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLine
import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.pos.InvoicePayment
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.pos.OverpaidStatus
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentStatus
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** `GET /pos/stock`: số lượng là chuỗi thập phân 3 chữ số; null là không giới hạn (dịch vụ). */
@JsonClass(generateAdapter = true)
data class StockLevelDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "sellable_quantity") val sellableQuantity: String? = null
) {
    fun toDomain() = StockLevel(productId, sellableQuantity?.toBigDecimalOrNull())
}

@JsonClass(generateAdapter = true)
data class PaymentOptionDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "account_type") val accountType: String = "CASH",
    @Json(name = "bank_name") val bankName: String? = null,
    @Json(name = "supports_qr") val supportsQr: Boolean = false,
    @Json(name = "methods") val methods: List<String> = emptyList()
) {
    fun toDomain() = PaymentOption(
        id = id, name = name, accountType = accountType, bankName = bankName, supportsQr = supportsQr,
        methods = methods.map { PaymentMethod.fromCode(it) }
    )
}

@JsonClass(generateAdapter = true)
data class InvoicePaymentDto(
    @Json(name = "id") val id: String,
    @Json(name = "method") val method: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "tendered_amount") val tenderedAmount: Long? = null,
    @Json(name = "change_amount") val changeAmount: Long? = null,
    @Json(name = "status") val status: String = "PENDING",
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "transfer_code") val transferCode: String? = null,
    @Json(name = "qr_payload") val qrPayload: String? = null,
    @Json(name = "bank_code") val bankCode: String? = null,
    @Json(name = "account_number") val accountNumber: String? = null,
    @Json(name = "account_holder") val accountHolder: String? = null,
    @Json(name = "transfer_content") val transferContent: String? = null,
    @Json(name = "overpaid_amount") val overpaidAmount: Long = 0L,
    @Json(name = "overpaid_resolution") val overpaidResolution: String? = null
) {
    fun toDomain() = InvoicePayment(
        id = id, method = PaymentMethod.fromCode(method), accountId = accountId, accountName = accountName,
        amount = paymentAmount, tenderedAmount = tenderedAmount, changeAmount = changeAmount,
        status = PaymentStatus.fromCode(status), expiresAt = expiresAt, transferCode = transferCode,
        qrPayload = qrPayload, bankCode = bankCode, accountNumber = accountNumber,
        accountHolder = accountHolder, transferContent = transferContent,
        overpaidAmount = overpaidAmount, overpaidResolution = overpaidResolution
    )
}

@JsonClass(generateAdapter = true)
data class InvoiceLineDto(
    @Json(name = "id") val id: String,
    @Json(name = "line_no") val lineNo: Int = 0,
    @Json(name = "line_type") val lineType: String = "NORMAL",
    @Json(name = "parent_id") val parentId: String? = null,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "quantity") val quantity: Double = 0.0,
    @Json(name = "list_price") val listPrice: Long = 0L,
    @Json(name = "selling_price") val sellingPrice: Long = 0L,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "serial") val serial: String? = null,
    @Json(name = "warranty_end_date") val warrantyEndDate: String? = null,
    @Json(name = "returned_quantity") val returnedQuantity: Double = 0.0
) {
    fun toDomain() = InvoiceLine(
        id = id, lineNo = lineNo, lineType = InvoiceLineType.fromCode(lineType), parentId = parentId,
        productId = productId, productName = productName, sku = sku, unit = unit, quantity = quantity,
        listPrice = listPrice, sellingPrice = sellingPrice, discountAmount = discountAmount, amount = amount,
        serial = serial, warrantyEndDate = warrantyEndDate, returnedQuantity = returnedQuantity
    )
}

@JsonClass(generateAdapter = true)
data class InvoiceSummaryDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "status") val status: String = "PENDING_PAYMENT",
    @Json(name = "created_by_name") val createdByName: String? = null,
    @Json(name = "customer_name") val customerName: String? = null,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "created_time") val createdTime: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "pending_expires_at") val pendingExpiresAt: String? = null,
    @Json(name = "overpaid_amount") val overpaidAmount: Long = 0L,
    @Json(name = "overpaid_status") val overpaidStatus: String? = null
) {
    fun toDomain() = InvoiceSummary(
        id = id, code = invoiceCode, status = InvoiceStatus.fromCode(status), createdByName = createdByName,
        customerName = customerName, totalAmount = totalAmount, discountAmount = discountAmount,
        paymentAmount = paymentAmount, paidAmount = paidAmount, createdTime = createdTime,
        completedAt = completedAt, pendingExpiresAt = pendingExpiresAt,
        overpaidAmount = overpaidAmount, overpaidStatus = OverpaidStatus.fromCode(overpaidStatus)
    )
}

/** Hóa đơn đầy đủ: máy chủ trả phẳng (các trường của bản tóm tắt cùng cấp với dòng và thanh toán). */
@JsonClass(generateAdapter = true)
data class InvoiceDto(
    @Json(name = "id") val id: String,
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "status") val status: String = "PENDING_PAYMENT",
    @Json(name = "created_by_name") val createdByName: String? = null,
    @Json(name = "customer_name") val customerName: String? = null,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "created_time") val createdTime: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "pending_expires_at") val pendingExpiresAt: String? = null,
    @Json(name = "voucher_code") val voucherCode: String? = null,
    @Json(name = "voucher_discount_amount") val voucherDiscountAmount: Long = 0L,
    @Json(name = "manual_discount_amount") val manualDiscountAmount: Long = 0L,
    @Json(name = "loyalty_discount_amount") val loyaltyDiscountAmount: Long = 0L,
    @Json(name = "remaining_amount") val remainingAmount: Long = 0L,
    @Json(name = "loyalty_points_earned") val loyaltyPointsEarned: Int = 0,
    @Json(name = "loyalty_points_redeemed") val loyaltyPointsRedeemed: Int = 0,
    @Json(name = "cancel_reason") val cancelReason: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "lines") val lines: List<InvoiceLineDto> = emptyList(),
    @Json(name = "payments") val payments: List<InvoicePaymentDto> = emptyList(),
    @Json(name = "overpaid_amount") val overpaidAmount: Long = 0L,
    @Json(name = "overpaid_status") val overpaidStatus: String? = null
) {
    fun toDomain() = Invoice(
        summary = InvoiceSummary(
            id = id, code = invoiceCode, status = InvoiceStatus.fromCode(status), createdByName = createdByName,
            customerName = customerName, totalAmount = totalAmount, discountAmount = discountAmount,
            paymentAmount = paymentAmount, paidAmount = paidAmount, createdTime = createdTime,
            completedAt = completedAt, pendingExpiresAt = pendingExpiresAt,
            overpaidAmount = overpaidAmount, overpaidStatus = OverpaidStatus.fromCode(overpaidStatus)
        ),
        voucherCode = voucherCode, voucherDiscountAmount = voucherDiscountAmount,
        manualDiscountAmount = manualDiscountAmount, loyaltyDiscountAmount = loyaltyDiscountAmount,
        remainingAmount = remainingAmount, loyaltyPointsEarned = loyaltyPointsEarned,
        loyaltyPointsRedeemed = loyaltyPointsRedeemed, cancelReason = cancelReason, note = note,
        lines = lines.map { it.toDomain() }, payments = payments.map { it.toDomain() }
    )
}
