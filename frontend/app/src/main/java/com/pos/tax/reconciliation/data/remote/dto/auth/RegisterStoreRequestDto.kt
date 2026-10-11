package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RegisterStoreRequestDto(
    @Json(name = "store_name") val storeName: String,
    @Json(name = "admin_name") val adminName: String,
    @Json(name = "email") val email: String,
    @Json(name = "password") val password: String,
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "business_type") val businessType: String? = null
)
