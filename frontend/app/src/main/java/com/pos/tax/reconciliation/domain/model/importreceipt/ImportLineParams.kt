package com.pos.tax.reconciliation.domain.model.importreceipt

import java.math.BigDecimal
import java.math.RoundingMode

/** Một dòng hàng khi lập phiếu nhập. */
data class ImportLineParams(
    val productId: String,
    /** Tối đa 3 chữ số thập phân. */
    val quantity: Double,
    /** Đơn giá nhập, đồng (không âm). */
    val unitPrice: Long,
    /** Bắt buộc cùng [expiryDate] với hàng theo dõi hạn dùng. */
    val batchCode: String? = null,
    /** Dạng yyyy-MM-dd, không ở quá khứ. */
    val expiryDate: String? = null
) {
    /** Thành tiền = số lượng × đơn giá, làm tròn về đồng (M3-R1). */
    val amount: Long
        get() = BigDecimal.valueOf(quantity).multiply(BigDecimal.valueOf(unitPrice))
            .setScale(0, RoundingMode.HALF_UP).toLong()
}
