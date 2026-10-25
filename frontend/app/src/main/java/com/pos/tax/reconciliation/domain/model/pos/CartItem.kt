package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Dòng giỏ hàng trên máy. Mọi số tiền ở đây chỉ là **tạm tính** từ giá niêm yết trong bộ đệm;
 * hóa đơn thật theo phản hồi chốt đơn của máy chủ (BR-POS-01).
 * Hàng có bảo hành: mỗi đơn vị một dòng, `quantity = 1`, có [serial].
 */
data class CartItem(
    /** Mã cục bộ, ổn định, dùng làm `key` cho danh sách. */
    val lineId: String,
    val product: CatalogProduct,
    val quantity: Double,
    val serial: String? = null,
    val priceOverride: PriceOverride? = null
) {
    val unitPrice: Long get() = priceOverride?.price ?: product.sellingPrice

    /** Tạm tính, làm tròn đồng. */
    val estimatedAmount: Long
        get() = BigDecimal.valueOf(unitPrice).multiply(BigDecimal.valueOf(quantity))
            .setScale(0, RoundingMode.HALF_UP).toLong()

    /** Có phải dòng cần serial (hàng có bảo hành). */
    val requiresSerial: Boolean get() = product.trackWarranty
}
