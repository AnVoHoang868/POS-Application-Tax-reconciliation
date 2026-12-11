package com.pos.tax.reconciliation.data.remote.dto.pos

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /pos/checkout. Trường null không được gửi. `quantity` là chuỗi thập phân 3 chữ số ("1.000"). */
@JsonClass(generateAdapter = true)
data class CheckoutRequestDto(
    @Json(name = "id") val id: String,
    @Json(name = "device_id") val deviceId: String? = null,
    @Json(name = "customer_id") val customerId: String? = null,
    @Json(name = "voucher_code") val voucherCode: String? = null,
    @Json(name = "manual_discount") val manualDiscount: ManualDiscountDto? = null,
    @Json(name = "loyalty_points_to_redeem") val loyaltyPointsToRedeem: Int = 0,
    @Json(name = "items") val items: List<CheckoutItemDto>,
    @Json(name = "payments") val payments: List<PaymentInputDto> = emptyList(),
    @Json(name = "note") val note: String? = null,
    @Json(name = "buyer") val buyer: BuyerDto? = null
)

@JsonClass(generateAdapter = true)
data class BuyerDto(
    @Json(name = "type") val type: String,
    @Json(name = "name") val name: String,
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "email") val email: String? = null
)

@JsonClass(generateAdapter = true)
data class ManualDiscountDto(
    @Json(name = "amount") val amount: Long,
    @Json(name = "reason") val reason: String
)

@JsonClass(generateAdapter = true)
data class PriceOverrideDto(
    @Json(name = "price") val price: Long,
    @Json(name = "reason") val reason: String
)

@JsonClass(generateAdapter = true)
data class CheckoutItemDto(
    @Json(name = "product_id") val productId: String,
    @Json(name = "quantity") val quantity: String,
    @Json(name = "serial") val serial: String? = null,
    @Json(name = "price_override") val priceOverride: PriceOverrideDto? = null
)

@JsonClass(generateAdapter = true)
data class PaymentInputDto(
    @Json(name = "id") val id: String,
    @Json(name = "method") val method: String,
    @Json(name = "account_id") val accountId: String,
    @Json(name = "amount") val amount: Long,
    @Json(name = "tendered_amount") val tenderedAmount: Long? = null
)

@JsonClass(generateAdapter = true)
data class ConfirmPaymentDto(@Json(name = "note") val note: String? = null)

@JsonClass(generateAdapter = true)
data class CancelPendingDto(@Json(name = "reason") val reason: String)
