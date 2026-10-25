package com.pos.tax.reconciliation.domain.model.pos

import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig

/** Kết quả tạm tính của giỏ. `payable` là số khách phải trả nếu máy chủ tính giống máy. */
data class CartEstimate(
    val total: Long,
    val voucherDiscount: Long,
    val manualDiscount: Long,
    val loyaltyDiscount: Long
) {
    val discount: Long get() = voucherDiscount + manualDiscount + loyaltyDiscount
    val payable: Long get() = total - discount
}

object CartCalculator {

    /**
     * Thứ tự giảm theo M5-R2: voucher → thủ công → điểm. Mỗi khoản bị chặn để tổng giảm không vượt
     * tổng tiền (không bao giờ ra số âm).
     */
    fun estimate(
        items: List<CartItem>,
        voucherDiscount: Long = 0L,
        manualDiscount: Long = 0L,
        loyaltyDiscount: Long = 0L
    ): CartEstimate {
        val total = items.sumOf { it.estimatedAmount }
        val voucher = voucherDiscount.coerceIn(0L, total)
        val manual = manualDiscount.coerceIn(0L, total - voucher)
        val loyalty = loyaltyDiscount.coerceIn(0L, total - voucher - manual)
        return CartEstimate(total, voucher, manual, loyalty)
    }

    fun loyaltyDiscount(points: Int, config: LoyaltyConfig): Long =
        if (!config.isEnabled || points <= 0) 0L else points.toLong() * (config.redeemValue ?: 0)

    /** Số điểm tối đa đổi được: không quá điểm đang có và không vượt số tiền còn phải trả. */
    fun maxRedeemablePoints(customerPoints: Int, config: LoyaltyConfig, payableBeforeLoyalty: Long): Int {
        if (!config.isEnabled || customerPoints <= 0 || payableBeforeLoyalty <= 0) return 0
        val byAmount = payableBeforeLoyalty / (config.redeemValue ?: 1)
        return minOf(customerPoints.toLong(), byAmount).toInt()
    }
}
