package com.pos.tax.reconciliation.domain.model.returns

import com.pos.tax.reconciliation.domain.model.pos.InvoiceLineType
import java.math.BigDecimal

/** Dòng hóa đơn trong kết quả tra cứu trả hàng. Dòng con combo không trả riêng (returnableQuantity = 0). */
data class ReturnableLine(
    val invoiceDetailId: String,
    val lineType: InvoiceLineType,
    val parentId: String?,
    val productId: String,
    val productName: String,
    val sku: String,
    val batchId: String?,
    val quantity: BigDecimal,
    val returnedQuantity: BigDecimal,
    val returnableQuantity: BigDecimal,
    /** Thành tiền sau giảm của cả dòng. */
    val amount: Long,
    val serial: String?
) {
    val isSelectable: Boolean get() = lineType != InvoiceLineType.COMBO_CHILD && returnableQuantity.signum() > 0
}
