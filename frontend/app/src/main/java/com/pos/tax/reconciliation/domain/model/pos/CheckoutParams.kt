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
    val note: String?,
    val buyer: BuyerParams? = null
)

/** Buyer of the e-invoice when the customer asks for a company invoice. `type` is "company" or "personal". */
data class BuyerParams(
    val type: String,
    val name: String,
    val taxCode: String?,
    val address: String?,
    val email: String?,
    /** Person who buys, when `name` is the company (e-invoice replacement or info adjustment only). */
    val contactName: String? = null,
    val phone: String? = null
)

/** Client-side checks that mirror the server rules, so the cashier sees the error before submitting. */
object BuyerRules {
    private val TAX_CODE_LENGTHS = setOf(10, 13)

    /** Tax code without the branch hyphen, or null when it is not 10 or 13 digits. */
    fun normalizeTaxCode(raw: String): String? {
        val clean = raw.trim().replace("-", "")
        return clean.takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.length in TAX_CODE_LENGTHS }
    }

    fun isValidEmail(raw: String): Boolean = raw.isBlank() || ('@' in raw && ' ' !in raw.trim())

    /** Phone as the server accepts it: 8 to 15 digits, an optional leading plus. Blank means "not entered". */
    fun isValidPhone(raw: String): Boolean = raw.isBlank() || raw.trim().removePrefix("+").let { it.all(Char::isDigit) && it.length in 8..15 }
}

