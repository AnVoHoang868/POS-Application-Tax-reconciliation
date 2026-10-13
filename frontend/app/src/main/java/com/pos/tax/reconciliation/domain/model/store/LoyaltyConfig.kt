package com.pos.tax.reconciliation.domain.model.store

/** Cấu hình tích điểm của cửa hàng. Tính năng điểm chỉ bật khi đặt đủ cả hai giá trị. */
data class LoyaltyConfig(
    /** Số tiền (đồng) mua được 1 điểm. */
    val earnPerAmount: Int?,
    /** Giá trị quy đổi (đồng) của 1 điểm. */
    val redeemValue: Int?
) {
    val isEnabled: Boolean
        get() = (earnPerAmount ?: 0) > 0 && (redeemValue ?: 0) > 0

    companion object {
        val Disabled = LoyaltyConfig(null, null)
    }
}
