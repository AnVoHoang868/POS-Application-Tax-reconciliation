package com.pos.tax.reconciliation.data.remote.dto.store

import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** GET /store/settings: chỉ đọc các khóa FE cần, khóa khác bị bỏ qua. */
@JsonClass(generateAdapter = true)
data class StoreSettingsDto(
    @Json(name = "loyalty_earn_per_amount") val loyaltyEarnPerAmount: Int? = null,
    @Json(name = "loyalty_redeem_value") val loyaltyRedeemValue: Int? = null
) {
    fun toLoyaltyConfig() = LoyaltyConfig(earnPerAmount = loyaltyEarnPerAmount, redeemValue = loyaltyRedeemValue)
}
