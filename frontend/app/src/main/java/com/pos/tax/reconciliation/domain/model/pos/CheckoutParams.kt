package com.pos.tax.reconciliation.domain.model.pos

data class ManualDiscount(val amount: Long, val reason: String)

data class PriceOverride(val price: Long, val reason: String)

/** Một dòng gửi chốt đơn. Hàng có serial: mỗi đơn vị một dòng, `quantity = 1`. */
data class CheckoutItemParams(
    val productId: String,
    val quantity: Double,
    val serial: String? = null,
    val priceOverride: PriceOverride? = null
)

/** Khoản thanh toán; [id] là UUIDv7 sinh ở ViewModel để gửi lại không tạo trùng. */
data class PaymentParams(
    val id: String,
    val method: PaymentMethod,
    val accountId: String,
    val amount: Long,
    val tenderedAmount: Long? = null
)

/** Chốt đơn; [id] là UUIDv7 của hóa đơn, sinh một lần khi mở màn hình thanh toán. */
data class CheckoutParams(
    val id: String,
    val deviceId: String?,
    val customerId: String?,
    val voucherCode: String?,
    val manualDiscount: ManualDiscount?,
    val loyaltyPointsToRedeem: Int,
    val items: List<CheckoutItemParams>,
    val payments: List<PaymentParams>,
    val note: String?
)
