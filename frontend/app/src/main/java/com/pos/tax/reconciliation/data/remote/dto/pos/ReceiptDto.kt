package com.pos.tax.reconciliation.data.remote.dto.pos

import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import com.pos.tax.reconciliation.domain.model.pos.InvoiceStatus
import com.pos.tax.reconciliation.domain.model.pos.PaymentMethod
import com.pos.tax.reconciliation.domain.model.pos.PaymentStatus
import com.pos.tax.reconciliation.domain.model.pos.Receipt
import com.pos.tax.reconciliation.domain.model.pos.ReceiptLine
import com.pos.tax.reconciliation.domain.model.pos.ReceiptPayment
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ReceiptStoreDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "tax_code") val taxCode: String? = null
)

@JsonClass(generateAdapter = true)
data class ReceiptLineDto(
    @Json(name = "line_no") val lineNo: Int = 0,
    @Json(name = "line_type") val lineType: String = "NORMAL",
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "sku") val sku: String = "",
    @Json(name = "unit") val unit: String? = null,
    @Json(name = "quantity") val quantity: Double = 0.0,
    @Json(name = "selling_price") val sellingPrice: Long = 0L,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "serial") val serial: String? = null,
    @Json(name = "warranty_end_date") val warrantyEndDate: String? = null
)

@JsonClass(generateAdapter = true)
data class ReceiptPaymentDto(
    @Json(name = "method") val method: String = "CASH",
    @Json(name = "account_name") val accountName: String = "",
    @Json(name = "amount") val amount: Long = 0L,
    @Json(name = "tendered_amount") val tenderedAmount: Long? = null,
    @Json(name = "change_amount") val changeAmount: Long? = null,
    @Json(name = "status") val status: String = "CONFIRMED"
)

@JsonClass(generateAdapter = true)
data class ReceiptDto(
    @Json(name = "store") val store: ReceiptStoreDto = ReceiptStoreDto(),
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "status") val status: String = "COMPLETED",
    @Json(name = "created_time") val createdTime: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "cashier_name") val cashierName: String? = null,
    @Json(name = "customer_name") val customerName: String? = null,
    @Json(name = "lines") val lines: List<ReceiptLineDto> = emptyList(),
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "voucher_discount_amount") val voucherDiscountAmount: Long = 0L,
    @Json(name = "manual_discount_amount") val manualDiscountAmount: Long = 0L,
    @Json(name = "loyalty_discount_amount") val loyaltyDiscountAmount: Long = 0L,
    @Json(name = "discount_amount") val discountAmount: Long = 0L,
    @Json(name = "payment_amount") val paymentAmount: Long = 0L,
    @Json(name = "paid_amount") val paidAmount: Long = 0L,
    @Json(name = "payments") val payments: List<ReceiptPaymentDto> = emptyList(),
    @Json(name = "footer") val footer: String? = null
) {
    fun toDomain() = Receipt(
        storeName = store.name, storePhone = store.phone, storeAddress = store.address, storeTaxCode = store.taxCode,
        invoiceCode = invoiceCode, status = InvoiceStatus.fromCode(status), createdTime = createdTime,
        completedAt = completedAt, cashierName = cashierName, customerName = customerName,
        lines = lines.map {
            ReceiptLine(
                lineNo = it.lineNo, lineType = InvoiceLineType.fromCode(it.lineType), productName = it.productName,
                sku = it.sku, unit = it.unit, quantity = it.quantity, sellingPrice = it.sellingPrice,
                discountAmount = it.discountAmount, amount = it.amount, serial = it.serial,
                warrantyEndDate = it.warrantyEndDate
            )
        },
        totalAmount = totalAmount, voucherDiscountAmount = voucherDiscountAmount,
        manualDiscountAmount = manualDiscountAmount, loyaltyDiscountAmount = loyaltyDiscountAmount,
        discountAmount = discountAmount, paymentAmount = paymentAmount, paidAmount = paidAmount,
        payments = payments.map {
            ReceiptPayment(
                method = PaymentMethod.fromCode(it.method), accountName = it.accountName, amount = it.amount,
                tenderedAmount = it.tenderedAmount, changeAmount = it.changeAmount,
                status = PaymentStatus.fromCode(it.status)
            )
        },
        footer = footer
    )
}
