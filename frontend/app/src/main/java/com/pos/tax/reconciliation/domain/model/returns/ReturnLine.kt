package com.pos.tax.reconciliation.domain.model.returns

import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import java.math.BigDecimal

data class ReturnLine(
    val id: String,
    val lineNo: Int,
    val lineType: InvoiceLineType,
    val invoiceDetailId: String,
    val productId: String,
    val productName: String,
    val sku: String,
    val batchId: String?,
    val quantity: BigDecimal,
    val refundPrice: Long,
    val amount: Long,
    /** true: nhập lại kho bán được; false: hàng lỗi/hỏng, ghi hủy. */
    val restock: Boolean,
    val serial: String?,
    val reason: String?
)
